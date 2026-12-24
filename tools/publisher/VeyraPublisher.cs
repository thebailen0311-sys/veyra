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

class SettingsForm : Form
{
    public Settings.Data cfg;
    TextBox live, pub, webhook, dl, claude, repo;
    Label status;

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
        AddBrowse(live, ref y, "Pick the live source folder");
        pub = AddRow("GitHub copy folder (cloned repo)", d.PublicDir, ref y);
        AddBrowse(pub, ref y, "Pick the GitHub copy folder");
        webhook = AddRow("Discord changelog webhook URL (stays on this computer)", d.Webhook, ref y);
        dl = AddRow("Download link for changelog.json (can be empty)", d.DownloadUrl, ref y);
        claude = AddRow("Claude CLI path (can be empty)", d.ClaudePath, ref y);
        repo = AddRow("GitHub repo URL", d.RepoUrl, ref y);
        status = new Label();
        status.AutoSize = true;
        status.ForeColor = Color.FromArgb(76, 224, 140);
        status.SetBounds(16, y + 4, 780, 20);
        Controls.Add(status);
        status.Text = "Claude found: " + (d.ClaudePath != "" && File.Exists(d.ClaudePath) ? "yes" : "no") + "   Webhook: " + (d.Webhook.Trim() != "" ? "yes" : "no") + "   GitHub sign-in: " + (Dist.GithubToken() != "" ? "yes" : "check");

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

    void AddBrowse(TextBox box, ref int y, string title)
    {
        var b = new Button();
        b.Text = "Browse";
        b.FlatStyle = FlatStyle.Flat;
        b.BackColor = Color.FromArgb(40, 40, 46);
        b.ForeColor = Color.FromArgb(235, 235, 235);
        b.SetBounds(ClientSize.Width - 106, y - 34, 90, 25);
        b.Click += delegate
        {
            using (var d = new FolderBrowserDialog())
            {
                d.Description = title;
                d.SelectedPath = box.Text;
                if (d.ShowDialog(this) == DialogResult.OK) box.Text = d.SelectedPath;
            }
        };
        Controls.Add(b);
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
