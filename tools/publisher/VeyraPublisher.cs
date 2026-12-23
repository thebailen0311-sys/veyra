using System;
using System.Collections;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Net;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;

/// Settings that stay on this computer (never in the repository).
static class Settings
{
    public class Data
    {
        public string LiveDir = "";
        public string PublicDir = "";
        public string Webhook = "";
        public string DownloadUrl = "";
        public string ClaudePath = "";
        public string RepoUrl = "";
        public string LastAnnouncedSha = "";
    }

    public static string Folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "VeyraPublisher");
    public static string FilePath = Path.Combine(Folder, "settings.json");

    public static Data Load(string root)
    {
        var d = new Data();
        d.LiveDir = Path.Combine(root, @"build\tree");
        d.PublicDir = Path.Combine(root, @"build\github\veyra");
        d.RepoUrl = "https://github.com/thebailen0311-sys/veyra";
        try
        {
            if (File.Exists(FilePath))
            {
                var s = new JavaScriptSerializer().DeserializeObject(File.ReadAllText(FilePath)) as Dictionary<string, object>;
                d.LiveDir = Str(s, "LiveDir", d.LiveDir);
                d.PublicDir = Str(s, "PublicDir", d.PublicDir);
                d.Webhook = Str(s, "Webhook", "");
                d.DownloadUrl = Str(s, "DownloadUrl", "");
                d.ClaudePath = Str(s, "ClaudePath", "");
                d.RepoUrl = Str(s, "RepoUrl", d.RepoUrl);
                d.LastAnnouncedSha = Str(s, "LastAnnouncedSha", "");
            }
        }
        catch (Exception) { }
        if (d.ClaudePath == "")
        {
            string home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
            string[] tries = { Path.Combine(home, @".local\bin\claude.exe"), Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), @"npm\claude.cmd") };
            foreach (string t in tries) if (File.Exists(t)) { d.ClaudePath = t; break; }
        }
        return d;
    }

    public static string Str(Dictionary<string, object> d, string key, string fallback)
    {
        object v;
        if (d != null && d.TryGetValue(key, out v) && v is string) return (string)v;
        return fallback;
    }

    public static void Save(Data d)
    {
        Directory.CreateDirectory(Folder);
        var s = new Dictionary<string, object>();
        s["LiveDir"] = d.LiveDir;
        s["PublicDir"] = d.PublicDir;
        s["Webhook"] = d.Webhook;
        s["DownloadUrl"] = d.DownloadUrl;
        s["ClaudePath"] = d.ClaudePath;
        s["RepoUrl"] = d.RepoUrl;
        s["LastAnnouncedSha"] = d.LastAnnouncedSha;
        File.WriteAllText(FilePath, new JavaScriptSerializer().Serialize(s));
    }
}

static class Shell
{
    public class Res { public int Code; public string Out = ""; public string Err = ""; }

    public static Res Run(string file, string args, string cwd, int timeoutMs, string stdin)
    {
        var psi = new ProcessStartInfo(file, args);
        psi.UseShellExecute = false;
        psi.RedirectStandardOutput = true;
        psi.RedirectStandardError = true;
        psi.RedirectStandardInput = stdin != null;
        psi.CreateNoWindow = true;
        if (cwd != null) psi.WorkingDirectory = cwd;
        psi.StandardOutputEncoding = Encoding.UTF8;
        psi.StandardErrorEncoding = Encoding.UTF8;
        try
        {
            using (var p = Process.Start(psi))
            {
                var o = p.StandardOutput.ReadToEndAsync();
                var e = p.StandardError.ReadToEndAsync();
                if (stdin != null) { p.StandardInput.Write(stdin); p.StandardInput.Close(); }
                if (!p.WaitForExit(timeoutMs)) { try { p.Kill(); } catch (Exception) { } return new Res { Code = -1, Out = o.Result, Err = "Timed out." }; }
                p.WaitForExit();
                return new Res { Code = p.ExitCode, Out = o.Result, Err = e.Result };
            }
        }
        catch (Exception ex) { return new Res { Code = -2, Err = ex.Message }; }
    }

    public static Res Git(string dir, string args, int timeoutMs)
    {
        return Run("git.exe", "-C \"" + dir + "\" " + args, null, timeoutMs, null);
    }
}

class Summary
{
    public string Title = "Update";
    public string Text = "";
    public List<string> Changes = new List<string>();
    public bool Ai;
}

/// Makes the release notes: Claude CLI when it is there, a simple built-in summary otherwise.
static class Brain
{
    public static Summary Make(string stat, string diff, string names, string claude, int timeoutMs)
    {
        Summary s = null;
        if (claude != "" && File.Exists(claude))
        {
            string prompt =
                "You write release notes for Veyra, a Minecraft PvP client with its own Windows launcher.\n" +
                "Here are the changes that are about to be pushed to GitHub.\n\n" +
                "CHANGED FILES:\n" + names + "\n\n" +
                "DIFF STAT:\n" + stat + "\n\n" +
                "DIFF (may be cut):\n" + diff + "\n\n" +
                "Reply with JSON only. No markdown fences and no text around it. Shape:\n" +
                "{\"title\": \"short title, at most 8 words\", \"summary\": \"two plain sentences about what changed for the player\", \"changes\": [\"short line\", \"short line\"]}\n" +
                "Rules: changes has 3 to 8 lines. Each line starts with a verb and has at most 90 characters. Use plain simple English. Use only facts from the diff. Do not invent features. Do not mention file names or code words.";
            var r = Shell.Run(claude, "-p", null, timeoutMs, prompt);
            if (r.Code == 0)
            {
                s = Parse(r.Out);
                if (s != null) s.Ai = true;
            }
        }
        if (s == null) s = Fallback(names, stat);
        return s;
    }

    public static Summary Parse(string text)
    {
        if (text == null) return null;
        int a = text.IndexOf('{');
        int b = text.LastIndexOf('}');
        if (a < 0 || b <= a) return null;
        try
        {
            var d = new JavaScriptSerializer().DeserializeObject(text.Substring(a, b - a + 1)) as Dictionary<string, object>;
            if (d == null) return null;
            var s = new Summary();
            s.Title = Clip(Settings.Str(d, "title", "").Trim(), 70);
            s.Text = Settings.Str(d, "summary", "").Trim();
            object ch;
            if (d.TryGetValue("changes", out ch) && ch is IList)
            {
                foreach (object o in (IList)ch)
                {
                    string line = (o == null ? "" : o.ToString()).Trim();
                    while (line.StartsWith("-") || line.StartsWith("*") || line.StartsWith("\u2022")) line = line.Substring(1).Trim();
                    if (line == "") continue;
                    s.Changes.Add(Clip(line, 110));
                    if (s.Changes.Count >= 8) break;
                }
            }
            if (s.Title == "" || s.Text == "" || s.Changes.Count == 0) return null;
            return s;
        }
        catch (Exception) { return null; }
    }

    public static Summary Fallback(string names, string stat)
    {
        var s = new Summary();
        s.Title = "Source update";
        int files = 0, add = 0, del = 0;
        Match m = Regex.Match(stat ?? "", "(\\d+) insertion");
        if (m.Success) add = int.Parse(m.Groups[1].Value);
        m = Regex.Match(stat ?? "", "(\\d+) deletion");
        if (m.Success) del = int.Parse(m.Groups[1].Value);
        var lines = new List<string>();
        foreach (string raw in (names ?? "").Split('\n'))
        {
            string line = raw.Trim();
            if (line == "") continue;
            string[] p = line.Split(new char[] { '\t' }, 2);
            if (p.Length < 2) continue;
            files++;
            string action = p[0].StartsWith("A") ? "Added" : p[0].StartsWith("D") ? "Removed" : p[0].StartsWith("R") ? "Renamed" : "Updated";
            if (lines.Count < 8) lines.Add(action + " " + Path.GetFileName(p[1]));
        }
        if (lines.Count == 0) lines.Add("Updated the source");
        s.Text = string.Format("{0} file(s) changed, {1} line(s) added and {2} line(s) removed.", files, add, del);
        s.Changes = lines;
        return s;
    }

    static string Clip(string s, int max)
    {
        if (s == null) return "";
        s = s.Replace("\r", " ").Replace("\n", " ").Trim();
        return s.Length <= max ? s : s.Substring(0, max - 3) + "...";
    }
}

/// The public changelog.json that the website reads.
static class Changelog
{
    public static Dictionary<string, object> Parse(string json)
    {
        if (json == null || json.Trim() == "") return null;
        try { return new JavaScriptSerializer().DeserializeObject(json) as Dictionary<string, object>; }
        catch (Exception) { return null; }
    }

    public static IList Entries(Dictionary<string, object> d)
    {
        object e;
        if (d != null && d.TryGetValue("entries", out e) && e is IList) return (IList)e;
        return new ArrayList();
    }

    public static string NextVersion(string oldJson)
    {
        var entries = Entries(Parse(oldJson));
        if (entries.Count > 0)
        {
            var top = entries[0] as Dictionary<string, object>;
            string v = Settings.Str(top, "version", "");
            var p = v.Split('.');
            int n;
            if (p.Length == 3 && int.TryParse(p[2], out n)) return p[0] + "." + p[1] + "." + (n + 1);
        }
        return "1.5.0";
    }

    public static string Build(string oldJson, string version, Summary sum, string date, string commitUrl, string downloadUrl, string shaFile)
    {
        var old = Parse(oldJson);
        var list = new ArrayList();
        var entry = new Dictionary<string, object>();
        entry["version"] = version;
        entry["title"] = sum.Title;
        entry["summary"] = sum.Text;
        entry["changes"] = sum.Changes;
        entry["date"] = date;
        entry["commit_url"] = commitUrl;
        entry["is_latest"] = true;
        if (downloadUrl != null && downloadUrl.Trim() != "") entry["download_url"] = downloadUrl.Trim();
        if (shaFile != null && File.Exists(shaFile))
        {
            foreach (string raw in File.ReadAllLines(shaFile))
            {
                string[] p = raw.Trim().Split(new char[] { ' ', '*' }, StringSplitOptions.RemoveEmptyEntries);
                if (p.Length < 2) continue;
                if (p[1].IndexOf("VeyraLauncher.exe", StringComparison.OrdinalIgnoreCase) >= 0)
                {
                    entry["sha256"] = p[0];
                    string exe = Path.Combine(Path.GetDirectoryName(shaFile), "VeyraLauncher.exe");
                    if (File.Exists(exe)) entry["file_size"] = new FileInfo(exe).Length;
                }
            }
        }
        list.Add(entry);
        foreach (object o in Entries(old))
        {
            var e = o as Dictionary<string, object>;
            if (e == null) continue;
            e["is_latest"] = false;
            list.Add(e);
        }
        var root = new Dictionary<string, object>();
        root["updated"] = DateTime.UtcNow.ToString("yyyy-MM-ddTHH:mm:ssZ");
        root["entries"] = list;
        return new JavaScriptSerializer().Serialize(root);
    }
}

/// Builds the release files and puts them on GitHub as a release.
static class Dist
{
    public static string ShPath()
    {
        string[] tries = { @"C:\Program Files\Git\bin\sh.exe", @"C:\Program Files\Git\usr\bin\sh.exe" };
        foreach (string t in tries) if (File.Exists(t)) return t;
        return "sh";
    }

    public static void PatchVersion(string pub, string ver)
    {
        string core = Path.Combine(pub, @"launcher\Core.cs");
        string t = File.ReadAllText(core);
        t = Regex.Replace(t, "(public const string Version = \")[^\"]+(\")", "$1" + ver + "$2");
        File.WriteAllText(core, t, new UTF8Encoding(false));
        string sh = Path.Combine(pub, @"launcher\build.sh");
        t = File.ReadAllText(sh);
        t = Regex.Replace(t, "(?m)^V=[0-9.]+", "V=" + ver);
        File.WriteAllText(sh, t, new UTF8Encoding(false));
        string[] props = { "gradle.properties", @"versions\26.1.2\gradle.properties", @"versions\26.2\gradle.properties", @"versions\26.3\gradle.properties" };
        foreach (string rel in props)
        {
            string f = Path.Combine(pub, rel);
            if (!File.Exists(f)) continue;
            string pr = File.ReadAllText(f);
            pr = Regex.Replace(pr, "(?m)^mod_version=.*$", "mod_version=" + ver);
            File.WriteAllText(f, pr, new UTF8Encoding(false));
        }
    }

    public static string GithubToken()
    {
        var r = Shell.Run("git.exe", "credential fill", null, 15000, "protocol=https\nhost=github.com\n\n");
        foreach (string raw in r.Out.Split('\n'))
        {
            string l = raw.Trim();
            if (l.StartsWith("password=")) return l.Substring(9);
        }
        return "";
    }

    static string Call(string url, string method, string token, string contentType, byte[] body, out int code)
    {
        code = 0;
        try
        {
            var req = (HttpWebRequest)WebRequest.Create(url);
            req.Method = method;
            req.UserAgent = "veyra-publisher";
            req.Accept = "application/vnd.github+json";
            req.Headers["X-GitHub-Api-Version"] = "2022-11-28";
            if (token != "") req.Headers["Authorization"] = "Bearer " + token;
            req.Timeout = 60000;
            req.ReadWriteTimeout = 300000;
            if (contentType != null) req.ContentType = contentType;
            if (body != null) { req.ContentLength = body.Length; using (Stream s = req.GetRequestStream()) s.Write(body, 0, body.Length); }
            using (var resp = (HttpWebResponse)req.GetResponse())
            using (var sr = new StreamReader(resp.GetResponseStream()))
            {
                code = (int)resp.StatusCode;
                return sr.ReadToEnd();
            }
        }
        catch (WebException ex)
        {
            string b = "";
            try { if (ex.Response != null) { code = (int)((HttpWebResponse)ex.Response).StatusCode; using (var sr = new StreamReader(ex.Response.GetResponseStream())) b = sr.ReadToEnd(); } }
            catch (Exception) { }
            return b;
        }
        catch (Exception ex) { return ex.Message; }
    }

    /// Creates the GitHub release v<ver> and uploads the launcher, the four jars and SHA256SUMS.txt. Returns the launcher download link (or "").
    public static string Publish(string pub, string ver, string sha, Summary sum, string token, out string log)
    {
        string repo = "thebailen0311-sys/veyra";
        string dist = Path.Combine(pub, "dist");
        string exe = Path.Combine(dist, "VeyraLauncher.exe");
        if (!File.Exists(exe)) { log = "No VeyraLauncher.exe in the build output. Release skipped."; return ""; }
        var payload = new Dictionary<string, object>();
        payload["tag_name"] = "v" + ver;
        payload["target_commitish"] = "main";
        payload["name"] = "Veyra " + ver;
        payload["body"] = sum.Text + "\n\n" + string.Join("\n", sum.Changes.Select(c => "- " + c).ToArray());
        payload["draft"] = false;
        payload["prerelease"] = false;
        string json = new JavaScriptSerializer().Serialize(payload);
        int code;
        string resp = Call("https://api.github.com/repos/" + repo + "/releases", "POST", token, "application/json", Encoding.UTF8.GetBytes(json), out code);
        if (code < 200 || code > 299) { log = "GitHub refused the release (" + code + "): " + Clip(resp, 180); return ""; }
        var d = new JavaScriptSerializer().DeserializeObject(resp) as Dictionary<string, object>;
        long id = 0;
        object idv;
        if (d != null && d.TryGetValue("id", out idv) && idv != null) long.TryParse(idv.ToString(), out id);
        if (id == 0) { log = "GitHub did not return a release id."; return ""; }

        string launcherUrl = "";
        var files = new List<string>();
        files.Add(exe);
        files.Add(Path.Combine(dist, "veyra-" + ver + "-mc1.21.11.jar"));
        files.Add(Path.Combine(dist, "veyra-" + ver + "-mc26.1.2.jar"));
        files.Add(Path.Combine(dist, "veyra-" + ver + "-mc26.2.jar"));
        files.Add(Path.Combine(dist, "veyra-" + ver + "-mc26.3.jar"));
        files.Add(Path.Combine(dist, "SHA256SUMS.txt"));
        int sent = 0;
        foreach (string f in files)
        {
            if (!File.Exists(f)) { log = "Missing release file: " + Path.GetFileName(f); continue; }
            string name = Path.GetFileName(f);
            byte[] data = File.ReadAllBytes(f);
            string up = Call("https://uploads.github.com/repos/" + repo + "/releases/" + id + "/assets?name=" + Uri.EscapeDataString(name), "POST", token, "application/octet-stream", data, out code);
            if (code < 200 || code > 299) { log = "Upload failed for " + name + " (" + code + ")."; return launcherUrl; }
            sent++;
            if (name == "VeyraLauncher.exe")
            {
                var a = new JavaScriptSerializer().DeserializeObject(up) as Dictionary<string, object>;
                launcherUrl = Settings.Str(a, "browser_download_url", "");
            }
        }
        log = "Release v" + ver + " is live on GitHub with " + sent + " files.";
        return launcherUrl;
    }

    static string Clip(string s, int max)
    {
        if (s == null) return "";
        s = s.Replace("\r", " ").Replace("\n", " ").Trim();
        return s.Length <= max ? s : s.Substring(0, max);
    }
}

static class Program
{
    public static string ProjectRoot()
    {
        string dir = Application.StartupPath;
        if (string.Equals(Path.GetFileName(dir), "dist", StringComparison.OrdinalIgnoreCase))
        {
            string up = Path.GetDirectoryName(dir);
            if (up != null) dir = up;
        }
        return dir;
    }

    public static void OpenUrl(string url)
    {
        try { Process.Start(url); } catch (Exception) { }
    }

    [STAThread]
    static void Main(string[] args)
    {
        if (args.Length > 0 && args[0] == "--check")
        {
            Check(args.Length > 1 ? args[1] : null);
            return;
        }
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        Application.Run(new MainForm());
    }

    /// Self test without the window. Writes to the file given as the second argument.
    static void Check(string outFile)
    {
        var sb = new StringBuilder();
        try
        {
            string root = ProjectRoot();
            var cfg = Settings.Load(root);
            sb.AppendLine("root: " + root);
            sb.AppendLine("live: " + cfg.LiveDir + " exists=" + Directory.Exists(cfg.LiveDir));
            sb.AppendLine("public: " + cfg.PublicDir + " exists=" + Directory.Exists(cfg.PublicDir));
            sb.AppendLine("claude: " + cfg.ClaudePath + " exists=" + (cfg.ClaudePath != "" && File.Exists(cfg.ClaudePath)));
            sb.AppendLine("repo: " + cfg.RepoUrl);
            var st = Shell.Git(cfg.PublicDir, "status -sb", 15000);
            sb.AppendLine("public status: " + st.Out.Trim());
            var s = Brain.Fallback("M\tsrc/a.java\nA\tsrc/b.java\n", " 2 files changed, 5 insertions(+), 1 deletion(-)");
            sb.AppendLine("fallback: " + s.Title + " | " + s.Text + " | " + string.Join("; ", s.Changes.ToArray()));
            string cl = Path.Combine(cfg.PublicDir, "changelog.json");
            sb.AppendLine("changelog exists: " + File.Exists(cl));
            if (File.Exists(cl))
            {
                string old = File.ReadAllText(cl);
                sb.AppendLine("next version: " + Changelog.NextVersion(old));
                string built = Changelog.Build(old, Changelog.NextVersion(old), s, "2026-12-23", cfg.RepoUrl + "/commit/test", "", null);
                var parsed = Changelog.Parse(built);
                sb.AppendLine("built entries: " + Changelog.Entries(parsed).Count);
            }
            sb.AppendLine("ok");
        }
        catch (Exception ex) { sb.AppendLine("ERROR: " + ex); }
        if (outFile != null) File.WriteAllText(outFile, sb.ToString());
    }
}

class MainForm : Form
{
    Settings.Data cfg;
    string root;
    Label title, infoLabel, commitLabel;
    LinkLabel repoLink;
    ListView list;
    TextBox diffBox, logBox;
    Button pushBtn, settingsBtn, refreshBtn;
    System.Windows.Forms.Timer timer;
    bool pushing;
    bool refreshBusy;
    string sig = "";
    string selFile = "";
    string selState = "";
    string diffSig = "";

    public MainForm()
    {
        root = Program.ProjectRoot();
        cfg = Settings.Load(root);
        Text = "Veyra Publisher";
        BackColor = Color.FromArgb(18, 18, 20);
        ForeColor = Color.FromArgb(235, 235, 235);
        Font = new Font("Segoe UI", 9.5f);
        ClientSize = new Size(1080, 760);
        MinimumSize = new Size(940, 640);
        StartPosition = FormStartPosition.CenterScreen;

        title = new Label();
        title.Text = "VEYRA PUBLISHER";
        title.Font = new Font("Segoe UI", 13f, FontStyle.Bold);
        title.ForeColor = Color.White;
        title.AutoSize = true;
        title.Location = new Point(16, 14);

        repoLink = new LinkLabel();
        repoLink.AutoSize = true;
        repoLink.Text = "Open GitHub repo";
        repoLink.LinkColor = Color.FromArgb(125, 235, 255);
        repoLink.LinkClicked += delegate { Program.OpenUrl(cfg.RepoUrl); };

        infoLabel = new Label();
        infoLabel.AutoSize = true;
        infoLabel.ForeColor = Color.FromArgb(160, 160, 175);
        infoLabel.Text = "Looking for changes...";

        commitLabel = new Label();
        commitLabel.AutoSize = true;
        commitLabel.ForeColor = Color.FromArgb(120, 120, 135);
        commitLabel.Text = "";

        list = new ListView();
        list.View = View.Details;
        list.FullRowSelect = true;
        list.HideSelection = false;
        list.MultiSelect = false;
        list.BackColor = Color.FromArgb(26, 26, 30);
        list.ForeColor = Color.FromArgb(235, 235, 235);
        list.BorderStyle = BorderStyle.FixedSingle;
        list.Columns.Add("State", 70);
        list.Columns.Add("File", 700);
        list.Columns.Add("Lines", 120);
        list.SelectedIndexChanged += delegate { OnSelect(); };

        diffBox = new TextBox();
        diffBox.Multiline = true;
        diffBox.ReadOnly = true;
        diffBox.ScrollBars = ScrollBars.Both;
        diffBox.WordWrap = false;
        diffBox.BackColor = Color.FromArgb(22, 22, 26);
        diffBox.ForeColor = Color.FromArgb(210, 210, 220);
        diffBox.Font = new Font("Consolas", 9.5f);
        diffBox.BorderStyle = BorderStyle.FixedSingle;

        pushBtn = new Button();
        pushBtn.Text = "PUSH TO GITHUB";
        pushBtn.Font = new Font("Segoe UI", 12f, FontStyle.Bold);
        pushBtn.BackColor = Color.White;
        pushBtn.ForeColor = Color.Black;
        pushBtn.FlatStyle = FlatStyle.Flat;
        pushBtn.FlatAppearance.BorderSize = 0;
        pushBtn.Cursor = Cursors.Hand;
        pushBtn.Click += delegate { StartPush(); };

        settingsBtn = MakeSmallButton("Settings", delegate { OpenSettings(); });
        refreshBtn = MakeSmallButton("Refresh", delegate { KickRefresh(); });

        logBox = new TextBox();
        logBox.Multiline = true;
        logBox.ReadOnly = true;
        logBox.ScrollBars = ScrollBars.Vertical;
        logBox.BackColor = Color.FromArgb(22, 22, 26);
        logBox.ForeColor = Color.FromArgb(210, 210, 220);
        logBox.Font = new Font("Consolas", 9.5f);
        logBox.BorderStyle = BorderStyle.FixedSingle;

        Controls.AddRange(new Control[] { title, repoLink, infoLabel, commitLabel, list, diffBox, pushBtn, settingsBtn, refreshBtn, logBox });

        timer = new System.Windows.Forms.Timer();
        timer.Interval = 2000;
        timer.Tick += delegate { KickRefresh(); };
        timer.Start();

        KickRefresh();
    }

    Button MakeSmallButton(string text, EventHandler onClick)
    {
        var b = new Button();
        b.Text = text;
        b.BackColor = Color.FromArgb(40, 40, 46);
        b.ForeColor = Color.FromArgb(235, 235, 235);
        b.FlatStyle = FlatStyle.Flat;
        b.FlatAppearance.BorderColor = Color.FromArgb(70, 70, 80);
        b.Cursor = Cursors.Hand;
        b.Click += onClick;
        return b;
    }

    protected override void OnResize(EventArgs e)
    {
        base.OnResize(e);
        LayoutAll();
    }

    void LayoutAll()
    {
        int w = ClientSize.Width, h = ClientSize.Height;
        if (w < 300 || h < 300) return;
        repoLink.Location = new Point(w - repoLink.Width - 16, 20);
        infoLabel.Location = new Point(16, 46);
        commitLabel.Location = new Point(16, 66);
        int top = 92;
        int bottomH = 190;
        int listH = (int)((h - top - bottomH - 10) * 0.40);
        list.SetBounds(12, top, w - 24, listH);
        list.Columns[1].Width = Math.Max(200, w - 24 - 70 - 120 - 24);
        int dy = top + listH + 8;
        diffBox.SetBounds(12, dy, w - 24, h - bottomH - dy - 8);
        int by = h - bottomH + 6;
        pushBtn.SetBounds(12, by, 280, 62);
        settingsBtn.SetBounds(304, by, 110, 32);
        refreshBtn.SetBounds(420, by, 110, 32);
        logBox.SetBounds(12, by + 72, w - 24, bottomH - 84);
    }

    static string StateOf(string xy)
    {
        xy = (xy ?? "").Trim();
        if (xy == "??") return "NEW";
        if (xy.StartsWith("A")) return "ADD";
        if (xy.StartsWith("D")) return "DEL";
        if (xy.StartsWith("R")) return "REN";
        if (xy.StartsWith("C")) return "COPY";
        if (xy.StartsWith("U")) return "CONFLICT";
        return "MOD";
    }

    void KickRefresh()
    {
        if (refreshBusy) return;
        refreshBusy = true;
        string live = cfg.LiveDir;
        ThreadPool.QueueUserWorkItem(delegate
        {
            string st = "", ns = "", lg = "";
            try
            {
                if (Directory.Exists(live))
                {
                    st = Shell.Git(live, "status --porcelain=v1", 10000).Out;
                    ns = Shell.Git(live, "diff --numstat", 10000).Out;
                    lg = Shell.Git(live, "log -1 --format=\"%h %s (%cr)\"", 10000).Out.Trim();
                }
            }
            catch (Exception) { }
            refreshBusy = false;
            if (IsDisposed) return;
            try { BeginInvoke((Action)delegate { ApplyLive(st, ns, lg); }); } catch (Exception) { }
        });
    }

    void ApplyLive(string st, string ns, string lg)
    {
        string s = st + "|" + lg;
        bool same = s == sig;
        sig = s;
        if (same) { RefreshDiff(false); return; }
        commitLabel.Text = lg == "" ? "Last commit: none (or the folder is missing)" : "Last commit: " + lg;

        var plus = new Dictionary<string, string>();
        foreach (string raw in ns.Split('\n'))
        {
            string[] p = raw.Trim().Split('\t');
            if (p.Length >= 3) plus[p[2].Trim()] = (p[0] == "-" ? "binary" : "+" + p[0] + " -" + p[1]);
        }
        var rows = new List<string[]>();
        foreach (string raw in st.Split('\n'))
        {
            string line = raw.TrimEnd('\r', '\n');
            if (line.Length < 4) continue;
            string xy = line.Substring(0, 2);
            string path = line.Substring(3);
            int arrow = path.IndexOf(" -> ");
            if (arrow >= 0) path = path.Substring(arrow + 4);
            if (path.StartsWith("\"") && path.EndsWith("\"") && path.Length > 1) path = path.Substring(1, path.Length - 2);
            string cnt = "";
            if (plus.ContainsKey(path)) cnt = plus[path];
            rows.Add(new string[] { StateOf(xy), path, cnt });
        }

        list.BeginUpdate();
        list.Items.Clear();
        int selIndex = -1;
        for (int i = 0; i < rows.Count; i++)
        {
            var it = new ListViewItem(rows[i][0]);
            it.SubItems.Add(rows[i][1]);
            it.SubItems.Add(rows[i][2]);
            it.Tag = rows[i][1];
            if (rows[i][1] == selFile) { selIndex = i; }
            list.Items.Add(it);
        }
        if (selIndex >= 0) { list.Items[selIndex].Selected = true; list.Items[selIndex].Focused = true; }
        list.EndUpdate();

        infoLabel.Text = rows.Count == 0 ? "No local changes in the live folder. Everything is committed." : rows.Count + " file(s) changed in the live folder. Click one to see its diff.";
        if (selFile != "" && selIndex < 0) { selFile = ""; selState = ""; diffBox.Text = ""; diffSig = ""; }
        RefreshDiff(true);
    }

    void OnSelect()
    {
        if (list.SelectedItems.Count == 0) { selFile = ""; selState = ""; diffBox.Text = ""; diffSig = ""; return; }
        ListViewItem it = list.SelectedItems[0];
        selFile = it.Tag as string;
        selState = it.Text;
        RefreshDiff(true);
    }

    void RefreshDiff(bool force)
    {
        string f = selFile, st = selState;
        string s = f + "|" + st;
        if (!force && s == diffSig) return;
        diffSig = s;
        if (f == "") { diffBox.Text = ""; return; }
        string live = cfg.LiveDir;
        ThreadPool.QueueUserWorkItem(delegate
        {
            string text = "";
            try
            {
                if (st == "NEW")
                {
                    string full = Path.Combine(live, f.Replace('/', '\\'));
                    if (File.Exists(full))
                    {
                        byte[] b = File.ReadAllBytes(full);
                        string t = Encoding.UTF8.GetString(b, 0, Math.Min(b.Length, 20000));
                        text = "(new file)\r\n" + t;
                    }
                }
                else
                {
                    text = Shell.Git(live, "diff -- \"" + f + "\"", 15000).Out;
                    if (text.Trim() == "") text = Shell.Git(live, "diff --cached -- \"" + f + "\"", 15000).Out;
                    if (text.Trim() == "") text = "(no text diff: binary file or unchanged)";
                }
            }
            catch (Exception ex) { text = ex.Message; }
            if (IsDisposed) return;
            try { BeginInvoke((Action)delegate { if (selFile == f && diffSig == s) diffBox.Text = text; }); } catch (Exception) { }
        });
    }

    void OpenSettings()
    {
        using (var f = new SettingsForm(cfg))
        {
            if (f.ShowDialog(this) == DialogResult.OK)
            {
                cfg = f.cfg;
                Settings.Save(cfg);
                sig = "";
                KickRefresh();
            }
        }
    }

    void StartPush()
    {
        if (pushing) return;
        pushing = true;
        pushBtn.Enabled = false;
        pushBtn.Text = "PUSHING...";
        logBox.Text = "";
        Log("Starting push...");
        ThreadPool.QueueUserWorkItem(delegate { RunPush(); });
    }

    void EndPush()
    {
        if (IsDisposed) return;
        try
        {
            BeginInvoke((Action)delegate
            {
                pushing = false;
                pushBtn.Enabled = true;
                pushBtn.Text = "PUSH TO GITHUB";
                sig = "";
                KickRefresh();
            });
        }
        catch (Exception) { }
    }

    void RunPush()
    {
        try
        {
            string live = cfg.LiveDir, pub = cfg.PublicDir;
            if (!Directory.Exists(live) || !Directory.Exists(pub)) { Log("Folder not found. Open Settings and check the folders."); return; }

            Log("Reading the old changelog...");
            string clPath = Path.Combine(pub, "changelog.json");
            string oldJson = File.Exists(clPath) ? File.ReadAllText(clPath) : "";

            Log("Copying the live source to the GitHub copy...");
            string rcArgs = "\"" + live + "\" \"" + pub + "\" /MIR /XD .git build dist run backup old .gradle config saves screenshots crash-reports logs node_modules .idea .vscode /XF .git clientid.txt *.log *.dat accounts.json settings.json changelog.json hs_err_pid* /NFL /NDL /NJH /NJS /NP";
            var rc = Shell.Run("robocopy.exe", rcArgs, null, 240000, null);
            if (rc.Code >= 8) { Log("Copy failed: " + Clean(rc.Out + rc.Err)); return; }
            if (oldJson != "" && !File.Exists(clPath)) File.WriteAllText(clPath, oldJson, new UTF8Encoding(false));

            string coreFile = Path.Combine(pub, @"launcher\Core.cs");
            if (File.Exists(coreFile) && Regex.IsMatch(File.ReadAllText(coreFile), "const\\s+string\\s+ClientId\\s*=\\s*\"[^\"]+\""))
            {
                Log("STOP: launcher/Core.cs has a hard-coded app id. It must stay out of the public source.");
                return;
            }
            if (File.Exists(Path.Combine(pub, @"launcher\clientid.txt")))
            {
                Log("STOP: launcher/clientid.txt is in the public copy. It must stay on this computer.");
                return;
            }

            Shell.Git(pub, "add -A", 30000);
            string stat = Shell.Git(pub, "diff --cached --stat", 30000).Out.Trim();
            if (stat == "")
            {
                string sb = Shell.Git(pub, "status -sb", 15000).Out;
                if (sb.IndexOf("ahead", StringComparison.OrdinalIgnoreCase) >= 0)
                {
                    Log("Nothing new to commit. Pushing earlier local commits...");
                    var pr0 = Shell.Git(pub, "push origin main", 120000);
                    if (pr0.Code != 0) { Log("Push failed: " + Clean(pr0.Err + pr0.Out)); Log("Press Push again to retry. The local commits are kept."); return; }
                    Log("Pushed.");
                    AnnounceTop(oldJson);
                }
                else Log("Nothing new to push. Make a change first.");
                return;
            }

            string diff = Shell.Git(pub, "diff --cached", 30000).Out;
            if (diff.Length > 16000) diff = diff.Substring(0, 16000) + "\n... (cut)";
            string names = Shell.Git(pub, "diff --cached --name-status", 15000).Out.Trim();

            Log("Making the summary...");
            Summary sum = Brain.Make(stat, diff, names, cfg.ClaudePath, 150000);
            Log(sum.Ai ? "Summary ready (Claude)." : "Summary ready (built-in summary, Claude was not used).");
            Log("Title: " + sum.Title);

            string ver = Changelog.NextVersion(oldJson);
            string title = "v" + ver + ": " + sum.Title;

            string tmp = Path.GetTempPath();
            string msg1 = Path.Combine(tmp, "veyra-publisher-msg1.txt");
            string msg2 = Path.Combine(tmp, "veyra-publisher-msg2.txt");
            File.WriteAllText(msg1, title + "\r\n\r\n" + sum.Text + "\r\n\r\n" + stat + "\r\n", Encoding.UTF8);
            var c1 = Shell.Git(pub, "commit -F \"" + msg1 + "\"", 30000);
            if (c1.Code != 0) { Log("Commit failed: " + Clean(c1.Err + c1.Out)); return; }
            string sha = Shell.Git(pub, "rev-parse --short HEAD", 10000).Out.Trim();
            string commitUrl = cfg.RepoUrl + "/commit/" + sha;

            string downloadUrl = "";
            Log("Building the new jars and launcher for v" + ver + " (this takes a few minutes)...");
            try
            {
                Dist.PatchVersion(pub, ver);
                string idFile = Path.Combine(root, @"launcher\clientid.txt"), idPub = Path.Combine(pub, @"launcher\clientid.txt");
                if (File.Exists(idFile)) File.Copy(idFile, idPub, true);
                var br = Shell.Run(Dist.ShPath(), "launcher/build.sh", pub, 1200000, null);
                try { if (File.Exists(idPub)) File.Delete(idPub); } catch (Exception) { }
                Shell.Git(pub, "checkout -- launcher/Core.cs launcher/build.sh gradle.properties versions/26.1.2/gradle.properties versions/26.2/gradle.properties versions/26.3/gradle.properties", 20000);
                if (br.Code != 0) Log("Build failed: " + Clean(br.Err + br.Out));
                else
                {
                    Log("Build done. Uploading the release v" + ver + " to GitHub...");
                    string token = Dist.GithubToken();
                    if (token == "") Log("No GitHub sign-in found for the release. The release was skipped.");
                    else
                    {
                        string rl;
                        downloadUrl = Dist.Publish(pub, ver, sha, sum, token, out rl);
                        Log(rl);
                    }
                }
            }
            catch (Exception ex)
            {
                Log("Build or release error: " + ex.Message);
                try { string ip = Path.Combine(pub, @"launcher\clientid.txt"); if (File.Exists(ip)) File.Delete(ip); } catch (Exception) { }
                try { Shell.Git(pub, "checkout -- launcher/Core.cs launcher/build.sh gradle.properties versions/26.1.2/gradle.properties versions/26.2/gradle.properties versions/26.3/gradle.properties", 20000); } catch (Exception) { }
            }

            string newJson = Changelog.Build(oldJson, ver, sum, DateTime.Now.ToString("yyyy-MM-dd"), commitUrl, downloadUrl != "" ? downloadUrl : cfg.DownloadUrl, Path.Combine(pub, @"dist\SHA256SUMS.txt"));
            File.WriteAllText(clPath, newJson, new UTF8Encoding(false));
            Shell.Git(pub, "add -A", 30000);
            File.WriteAllText(msg2, "changelog: v" + ver + "\r\n", Encoding.UTF8);
            Shell.Git(pub, "commit -F \"" + msg2 + "\"", 30000);

            Log("Pushing v" + ver + " to GitHub...");
            var pr = Shell.Git(pub, "push origin main", 150000);
            if (pr.Code != 0) { Log("Push failed: " + Clean(pr.Err + pr.Out)); Log("Press Push again to retry. The local commits are kept."); return; }
            Log("Pushed v" + ver + " (" + sha + "). changelog.json is updated.");

            Log(PostAnnouncement(ver, sum.Title, sum.Text, sum.Changes, commitUrl, sha));
        }
        catch (Exception ex) { Log("Error: " + ex.Message); }
        finally { EndPush(); }
    }

    void AnnounceTop(string json)
    {
        var entries = Changelog.Entries(Changelog.Parse(File.Exists(Path.Combine(cfg.PublicDir, "changelog.json")) ? File.ReadAllText(Path.Combine(cfg.PublicDir, "changelog.json")) : json));
        if (entries.Count == 0) return;
        var e = entries[0] as Dictionary<string, object>;
        if (e == null) return;
        string version = Settings.Str(e, "version", "");
        string commitUrl = Settings.Str(e, "commit_url", "");
        string sha = commitUrl.Substring(commitUrl.LastIndexOf('/') + 1);
        var changes = new List<string>();
        object ch;
        if (e.TryGetValue("changes", out ch) && ch is IList) foreach (object o in (IList)ch) changes.Add(o == null ? "" : o.ToString());
        Log(PostAnnouncement(version, Settings.Str(e, "title", ""), Settings.Str(e, "summary", ""), changes, commitUrl, sha));
    }

    string PostAnnouncement(string ver, string title, string text, List<string> changes, string commitUrl, string sha)
    {
        if (cfg.Webhook.Trim() == "")
        {
            cfg.LastAnnouncedSha = sha;
            Settings.Save(cfg);
            return "No Discord webhook in Settings. The announcement was not sent.";
        }
        if (sha == cfg.LastAnnouncedSha) return "Discord announcement already sent for this change.";

        string desc = (text ?? "") + "\n\n" + string.Join("\n", changes.Select(c => "- " + c).ToArray());
        if (desc.Length > 3800) desc = desc.Substring(0, 3800) + "...";

        var embed = new Dictionary<string, object>();
        embed["title"] = "Veyra v" + ver + " - " + title;
        embed["url"] = commitUrl;
        embed["description"] = desc;
        embed["color"] = 8244223;
        embed["timestamp"] = DateTime.UtcNow.ToString("yyyy-MM-ddTHH:mm:ssZ");
        var footer = new Dictionary<string, object>();
        footer["text"] = "Veyra changelog";
        embed["footer"] = footer;

        var payload = new Dictionary<string, object>();
        payload["username"] = "Veyra Changelog";
        payload["content"] = "@everyone **Veyra v" + ver + " is out** - " + title;
        var allowed = new Dictionary<string, object>();
        allowed["parse"] = new string[] { "everyone" };
        payload["allowed_mentions"] = allowed;
        payload["embeds"] = new object[] { embed };

        string json = new JavaScriptSerializer().Serialize(payload);
        try
        {
            var req = (HttpWebRequest)WebRequest.Create(cfg.Webhook.Trim());
            req.Method = "POST";
            req.ContentType = "application/json";
            req.Timeout = 20000;
            byte[] data = Encoding.UTF8.GetBytes(json);
            using (var st = req.GetRequestStream()) st.Write(data, 0, data.Length);
            using (var resp = (HttpWebResponse)req.GetResponse())
            {
                int code = (int)resp.StatusCode;
                if (code < 200 || code > 299) return "Discord answered " + code + ". The announcement was not sent.";
            }
            cfg.LastAnnouncedSha = sha;
            Settings.Save(cfg);
            return "Discord announcement sent.";
        }
        catch (WebException ex)
        {
            string body = "";
            try { if (ex.Response != null) using (var sr = new StreamReader(ex.Response.GetResponseStream())) body = sr.ReadToEnd(); }
            catch (Exception) { }
            if (body.Length > 200) body = body.Substring(0, 200);
            return "Discord error: " + ex.Message + " " + body;
        }
        catch (Exception ex) { return "Discord error: " + ex.Message; }
    }

    void Log(string s)
    {
        if (IsDisposed) return;
        string line = "[" + DateTime.Now.ToString("HH:mm:ss") + "] " + s;
        try
        {
            if (InvokeRequired) BeginInvoke((Action)delegate { AppendLog(line); });
            else AppendLog(line);
        }
        catch (Exception) { }
    }

    void AppendLog(string line)
    {
        try { logBox.AppendText(line + "\r\n"); }
        catch (Exception) { }
    }

    static string Clean(string s)
    {
        if (s == null) return "";
        s = s.Replace("\r", " ").Replace("\n", " ").Trim();
        return s.Length > 400 ? s.Substring(0, 400) : s;
    }
}

class SettingsForm : Form
{
    public Settings.Data cfg;
    TextBox live, pub, webhook, dl, claude, repo;

    public SettingsForm(Settings.Data d)
    {
        cfg = d;
        Text = "Publisher settings";
        BackColor = Color.FromArgb(24, 24, 28);
        ForeColor = Color.FromArgb(235, 235, 235);
        Font = new Font("Segoe UI", 9.5f);
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = false;
        MinimizeBox = false;
        StartPosition = FormStartPosition.CenterParent;
        ClientSize = new Size(820, 392);

        int y = 16;
        live = AddRow("Live source folder (where the AI edits)", d.LiveDir, ref y);
        pub = AddRow("GitHub copy folder (cloned repo)", d.PublicDir, ref y);
        webhook = AddRow("Discord changelog webhook URL (stays on this computer)", d.Webhook, ref y);
        dl = AddRow("Download link for changelog.json (can be empty)", d.DownloadUrl, ref y);
        claude = AddRow("Claude CLI path (can be empty)", d.ClaudePath, ref y);
        repo = AddRow("GitHub repo URL", d.RepoUrl, ref y);

        var save = new Button();
        save.Text = "Save";
        save.DialogResult = DialogResult.OK;
        save.BackColor = Color.White;
        save.ForeColor = Color.Black;
        save.FlatStyle = FlatStyle.Flat;
        save.SetBounds(ClientSize.Width - 110, y + 10, 94, 30);
        save.Click += delegate { SaveValues(); };
        Controls.Add(save);

        var cancel = new Button();
        cancel.Text = "Cancel";
        cancel.DialogResult = DialogResult.Cancel;
        cancel.SetBounds(ClientSize.Width - 210, y + 10, 94, 30);
        Controls.Add(cancel);
        AcceptButton = save;
        CancelButton = cancel;
    }

    TextBox AddRow(string label, string value, ref int y)
    {
        var l = new Label();
        l.Text = label;
        l.ForeColor = Color.FromArgb(170, 170, 185);
        l.SetBounds(16, y, 780, 20);
        Controls.Add(l);
        var t = new TextBox();
        t.Text = value ?? "";
        t.BackColor = Color.FromArgb(34, 34, 40);
        t.ForeColor = Color.FromArgb(240, 240, 240);
        t.BorderStyle = BorderStyle.FixedSingle;
        t.SetBounds(16, y + 22, ClientSize.Width - 32, 26);
        Controls.Add(t);
        y += 60;
        return t;
    }

    void SaveValues()
    {
        cfg.LiveDir = live.Text.Trim();
        cfg.PublicDir = pub.Text.Trim();
        cfg.Webhook = webhook.Text.Trim();
        cfg.DownloadUrl = dl.Text.Trim();
        cfg.ClaudePath = claude.Text.Trim();
        cfg.RepoUrl = repo.Text.Trim();
    }
}
