using System;
using System.Collections.Generic;
using System.Linq;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;

// ---------------------------------------------------------------------------
// Veyra Publisher - the window, the live feed of the agents' work, and the
// PUSH button.
// ---------------------------------------------------------------------------

/// Reads the live work of the AI agents on this computer: new or changed files,
/// a Claude Code session log, and running agent processes.
static class Live
{
    public class Change
    {
        public string State = "";
        public string Path = "";
        public string Lines = "";
        public DateTime Time = DateTime.MinValue;
    }

    public class Activity
    {
        public string Kind = "";   // CLAUDE, AGENT, FILE
        public string Text = "";
        public DateTime Time = DateTime.MinValue;
    }

    static DateTime lastScan = DateTime.MinValue;
    static Dictionary<string, DateTime> seen = new Dictionary<string, DateTime>();

    static readonly string[] SkipDir = { ".git", "build", "dist", "run", "backup", "old", ".gradle", "config", "saves", "screenshots", "crash-reports", "logs", "node_modules", ".idea", ".vscode", ".claude", ".freebuff", "bin", "obj" };

    static bool Skipped(string dir)
    {
        foreach (string s in SkipDir) if (string.Equals(s, dir, StringComparison.OrdinalIgnoreCase)) return true;
        return false;
    }

    /// All files under dir newer than since. Skips build output and hidden tool folders.
    public static List<Change> RecentFiles(string dir, DateTime since, int limit)
    {
        var list = new List<Change>();
        if (dir == "" || !Directory.Exists(dir)) return list;
        try
        {
            var stack = new Stack<string>();
            stack.Push(dir);
            int guard = 0;
            while (stack.Count > 0 && list.Count < 4000 && guard++ < 40000)
            {
                string cur = stack.Pop();
                string[] subs, files;
                try { subs = Directory.GetDirectories(cur); files = Directory.GetFiles(cur); }
                catch (Exception) { continue; }
                foreach (string d in subs) { if (!Skipped(Path.GetFileName(d))) stack.Push(d); }
                foreach (string f in files)
                {
                    DateTime t;
                    try { t = File.GetLastWriteTime(f); } catch (Exception) { continue; }
                    if (t < since) continue;
                    string name = Path.GetFileName(f);
                    if (name.EndsWith(".tmp", StringComparison.OrdinalIgnoreCase) || name.EndsWith(".log", StringComparison.OrdinalIgnoreCase)) continue;
                    var c = new Change();
                    c.Path = f.Substring(dir.Length).TrimStart('\\', '/');
                    c.Time = t;
                    c.State = "NEW";
                    list.Add(c);
                }
            }
        }
        catch (Exception) { }
        list.Sort(delegate(Change a, Change b) { return b.Time.CompareTo(a.Time); });
        if (list.Count > limit) list.RemoveRange(limit, list.Count - limit);
        return list;
    }

    /// Finds the newest Claude Code session log and returns its last text lines as CLAUDE activity.
    public static List<Activity> ClaudeTalk(string workDir, int max)
    {
        var list = new List<Activity>();
        try
        {
            string home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
            string baseDir = Path.Combine(home, ".claude");
            string proj = Path.Combine(baseDir, "projects");
            if (!Directory.Exists(proj)) return list;
            // Claude keeps each folder's sessions in a slug of its full path.
            string slug = Regex.Replace(Path.GetFullPath(workDir), "[^A-Za-z0-9]", "-");
            string folder = null;
            foreach (string d in Directory.GetDirectories(proj))
            {
                string n = Path.GetFileName(d);
                if (string.Equals(n, slug, StringComparison.OrdinalIgnoreCase)) { folder = d; break; }
            }
            if (folder == null) return list;
            string newest = null;
            DateTime best = DateTime.MinValue;
            foreach (string f in Directory.GetFiles(folder, "*.jsonl"))
            {
                DateTime t = File.GetLastWriteTime(f);
                if (t > best) { best = t; newest = f; }
            }
            if (newest == null) return list;
            var lines = ReadTail(newest, 64 * 1024);
            var js = new JavaScriptSerializer { MaxJsonLength = int.MaxValue };
            foreach (string raw in lines)
            {
                string l = raw.Trim();
                if (l == "") continue;
                try
                {
                    var d = js.DeserializeObject(l) as Dictionary<string, object>;
                    if (d == null) continue;
                    string type = Settings.Str(d, "type", "");
                    if (type != "assistant" && type != "user") continue;
                    object msgObj;
                    if (!d.TryGetValue("message", out msgObj) || !(msgObj is Dictionary<string, object>)) continue;
                    var msg = (Dictionary<string, object>) msgObj;
                    object cont;
                    if (!msg.TryGetValue("content", out cont)) continue;
                    string text = "";
                    if (cont is string) text = (string) cont;
                    else if (cont is System.Collections.IList)
                    {
                        foreach (object part in (System.Collections.IList) cont)
                        {
                            var p = part as Dictionary<string, object>;
                            if (p == null) continue;
                            string pt = Settings.Str(p, "type", "");
                            if (pt == "text") text += " " + Settings.Str(p, "text", "");
                        }
                    }
                    text = Regex.Replace(text ?? "", "\\s+", " ").Trim();
                    if (text == "") continue;
                    if (type == "user" && (text.StartsWith("<") || text.StartsWith("[Request interrupted"))) continue;
                    var a = new Activity();
                    a.Kind = type == "assistant" ? "CLAUDE" : "YOU";
                    a.Text = text.Length > 400 ? text.Substring(0, 400) + "..." : text;
                    DateTime ts;
                    string stamp = Settings.Str(d, "timestamp", "");
                    if (DateTime.TryParse(stamp, out ts)) a.Time = ts.ToLocalTime();
                    else a.Time = best;
                    list.Add(a);
                }
                catch (Exception) { }
            }
            if (list.Count > max) list.RemoveRange(0, list.Count - max);
        }
        catch (Exception) { }
        return list;
    }

    static List<string> ReadTail(string file, int bytes)
    {
        var lines = new List<string>();
        try
        {
            using (var fs = new FileStream(file, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete))
            {
                long len = fs.Length;
                long start = Math.Max(0, len - bytes);
                fs.Seek(start, SeekOrigin.Begin);
                var buf = new byte[len - start];
                fs.Read(buf, 0, buf.Length);
                string all = System.Text.Encoding.UTF8.GetString(buf);
                if (start > 0) { int nl = all.IndexOf('\n'); if (nl >= 0) all = all.Substring(nl + 1); }
                foreach (string l in all.Split('\n')) if (l.Trim() != "") lines.Add(l);
            }
        }
        catch (Exception) { }
        return lines;
    }

    /// Agent processes that are running now on this computer.
    public static List<string> AgentsNow(string liveDir)
    {
        var found = new List<string>();
        string[] names = { "claude", "codex", "gemini", "aider", "opencode", "cursor-agent", "freebuff", "copilot" };
        try
        {
            foreach (Process p in Process.GetProcesses())
            {
                string n = "";
                try { n = p.ProcessName.ToLowerInvariant(); } catch (Exception) { continue; }
                bool hit = false;
                foreach (string s in names) if (n == s || n.StartsWith(s + "-")) { hit = true; break; }
                if (!hit) continue;
                found.Add(char.ToUpperInvariant(p.ProcessName[0]) + p.ProcessName.Substring(1) + " (pid " + p.Id + ")");
            }
        }
        catch (Exception) { }
        return found;
    }

    /// New or changed files since the last call. The first call only records what is there.
    public static List<Change> Fresh(string liveDir)
    {
        var list = new List<Change>();
        if (liveDir == "" || !Directory.Exists(liveDir)) return list;
        if (lastScan == DateTime.MinValue)
        {
            lastScan = DateTime.Now.AddSeconds(-1);
            foreach (string f in Directory.GetFiles(liveDir, "*", SearchOption.AllDirectories))
            {
                if (f.IndexOf("\\node_modules\\", StringComparison.OrdinalIgnoreCase) >= 0) continue;
                try { seen[f] = File.GetLastWriteTime(f); } catch (Exception) { }
            }
            return list;
        }
        foreach (Change c in RecentFiles(liveDir, lastScan.AddSeconds(-1), 20))
        {
            string full = Path.Combine(liveDir, c.Path);
            DateTime t;
            try { t = File.GetLastWriteTime(full); } catch (Exception) { continue; }
            DateTime old;
            if (seen.TryGetValue(full, out old) && old >= t) continue;
            c.State = seen.ContainsKey(full) ? "EDIT" : "NEW";
            seen[full] = t;
            list.Add(c);
        }
        lastScan = DateTime.Now;
        return list;
    }
}

class MainForm : Form
{
    Settings.Data cfg;
    string root;

    // top bar
    Label brand, tagline;
    Panel statusPill;
    Label statusDot, statusText;
    BorderlessButton repoBtn, settingsBtn;

    // hero
    Panel hero;
    Label heroTitle, heroSub;
    BorderlessButton pushBtn, refreshBtn, changesChip, agentChip, buildChip;
    RoundButton pushPrimary;

    // tabs
    BorderlessButton tabFeed, tabChanges, tabBuild;
    Panel tabStrip;

    // feed
    ListBox feed;
    Panel feedWrap;
    Label feedEmpty;
    System.Windows.Forms.Timer feedTimer;
    bool feedFirst = true;

    // changes
    Panel changesWrap;
    ListView list;
    TextBox diffBox;
    Label infoLabel, commitLabel;
    Label emptyChanges;
    bool refreshBusy;
    string sig = "";
    string selFile = "";
    string selState = "";
    string diffSig = "";
    System.Windows.Forms.Timer pollTimer;

    // build log
    Panel buildWrap;
    TextBox logBox;

    // state
    string page = "feed";
    bool pushing;
    string lastCommit = "";
    int changeCount = 0;
    DateTime lastActivity = DateTime.MinValue;

    static readonly Color Ink = Color.FromArgb(8, 9, 14);
    static readonly Color Card = Color.FromArgb(17, 19, 27);
    static readonly Color Card2 = Color.FromArgb(23, 26, 37);
    static readonly Color Line = Color.FromArgb(36, 40, 56);
    static readonly Color TextC = Color.FromArgb(238, 240, 248);
    static readonly Color Dim = Color.FromArgb(140, 146, 168);
    static readonly Color Faint = Color.FromArgb(92, 98, 122);
    static readonly Color Accent = Color.FromArgb(76, 224, 255);
    static readonly Color Accent2 = Color.FromArgb(163, 123, 255);
    static readonly Color Good = Color.FromArgb(76, 224, 140);
    static readonly Color Warn = Color.FromArgb(255, 196, 86);

    public MainForm()
    {
        root = Program.ProjectRoot();
        cfg = Settings.Load(root);
        this.Text = "Veyra Publisher";
        BackColor = Ink;
        ForeColor = TextC;
        Font = new Font("Segoe UI", 9.5f);
        ClientSize = new Size(1160, 760);
        MinimumSize = new Size(980, 660);
        StartPosition = FormStartPosition.CenterScreen;
        DoubleBuffered = true;
        Icon = LoadIcon();

        BuildUi();
        LayoutAll();
        ShowPage("feed");
        pollTimer = new System.Windows.Forms.Timer();
        pollTimer.Interval = 2500;
        pollTimer.Tick += delegate { KickRefresh(); };
        pollTimer.Start();
        feedTimer = new System.Windows.Forms.Timer();
        feedTimer.Interval = 2000;
        feedTimer.Tick += delegate { TickFeed(); };
        feedTimer.Start();
        KickRefresh();
    }

    static Icon LoadIcon()
    {
        try
        {
            string p = Path.Combine(Application.StartupPath, "veyra.ico");
            if (!File.Exists(p)) p = Path.Combine(Application.StartupPath, @"..\launcher\veyra.ico");
            if (File.Exists(p)) return new Icon(p);
        }
        catch (Exception) { }
        return null;
    }

    // ------------------------------------------------------------------ UI
    void BuildUi()
    {
        brand = new Label();
        brand.Text = "VEYRA";
        brand.Font = new Font("Segoe UI", 15f, FontStyle.Bold);
        brand.ForeColor = Color.White;
        brand.AutoSize = true;
        brand.BackColor = Color.Transparent;

        tagline = new Label();
        tagline.Text = "PUBLISHER";
        tagline.Font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
        tagline.ForeColor = Accent;
        tagline.AutoSize = true;
        tagline.BackColor = Color.Transparent;

        statusPill = new Panel();
        statusPill.BackColor = Color.FromArgb(20, 24, 36);
        statusDot = new Label();
        statusDot.Text = "\u25CF";
        statusDot.ForeColor = Accent;
        statusDot.AutoSize = true;
        statusDot.BackColor = Color.Transparent;
        statusDot.Font = new Font("Segoe UI", 9f);
        statusText = new Label();
        statusText.Text = "Watching";
        statusText.ForeColor = Color.FromArgb(200, 206, 226);
        statusText.AutoSize = true;
        statusText.BackColor = Color.Transparent;
        statusPill.Controls.Add(statusDot);
        statusPill.Controls.Add(statusText);

        repoBtn = new BorderlessButton("GitHub repo", Color.FromArgb(26, 30, 44), Color.FromArgb(210, 214, 232), delegate { Program.OpenUrl(cfg.RepoUrl); });
        settingsBtn = new BorderlessButton("Settings", Color.FromArgb(26, 30, 44), Color.FromArgb(210, 214, 232), delegate { OpenSettings(); });

        // tabs
        tabStrip = new Panel();
        tabStrip.BackColor = Color.Transparent;
        tabFeed = new BorderlessButton("Agent feed", Ink, Dim, delegate { ShowPage("feed"); });
        tabChanges = new BorderlessButton("Changes", Ink, Dim, delegate { ShowPage("changes"); });
        tabBuild = new BorderlessButton("Build log", Ink, Dim, delegate { ShowPage("build"); });

        // hero
        hero = new GlassPanel();
        heroTitle = new Label();
        heroTitle.Text = "Ready to push";
        heroTitle.Font = new Font("Segoe UI", 20f, FontStyle.Bold);
        heroTitle.ForeColor = Color.White;
        heroTitle.AutoSize = true;
        heroTitle.BackColor = Color.Transparent;
        heroSub = new Label();
        heroSub.Text = "";
        heroSub.ForeColor = Dim;
        heroSub.AutoSize = true;
        heroSub.BackColor = Color.Transparent;
        hero.Controls.Add(heroTitle);
        hero.Controls.Add(heroSub);

        changesChip = new BorderlessButton("Changes: 0", Color.FromArgb(24, 28, 42), Accent, delegate { ShowPage("changes"); });
        agentChip = new BorderlessButton("Agents now: 0", Color.FromArgb(24, 28, 42), Accent2, delegate { ShowPage("feed"); });
        buildChip = new BorderlessButton("Last build: -", Color.FromArgb(24, 28, 42), Dim, delegate { ShowPage("build"); });
        repoBtn.TabStop = true;

        pushPrimary = new RoundButton();
        pushPrimary.Palette(Accent, Accent2);
        pushPrimary.Text = "PUSH  TO  GITHUB";
        pushPrimary.Font = new Font("Segoe UI", 12.5f, FontStyle.Bold);
        pushPrimary.ForeColor = Color.FromArgb(6, 10, 18);
        pushPrimary.Click += delegate { StartPush(); };
        refreshBtn = new BorderlessButton("Refresh", Color.FromArgb(26, 30, 44), Color.FromArgb(210, 214, 232), delegate { sig = ""; KickRefresh(); });

        // feed
        feedWrap = new Panel();
        feedWrap.BackColor = Card;
        feedWrap.Paint += PaintCard;
        feed = new ListBox();
        feed.DrawMode = DrawMode.OwnerDrawFixed;
        feed.IntegralHeight = false;
        feed.BorderStyle = BorderStyle.None;
        feed.BackColor = Card;
        feed.ForeColor = TextC;
        feed.Font = new Font("Segoe UI", 9.5f);
        feed.ItemHeight = 24;
        feed.DrawItem += DrawFeedItem;
        feedWrap.Controls.Add(feed);
        feedEmpty = new Label();
        feedEmpty.Text = "Waiting for the agents to do something...";
        feedEmpty.ForeColor = Faint;
        feedEmpty.AutoSize = true;
        feedEmpty.BackColor = Color.Transparent;
        feedWrap.Controls.Add(feedEmpty);
        feedEmpty.BringToFront();

        // changes
        changesWrap = new Panel();
        changesWrap.BackColor = Color.Transparent;
        infoLabel = new Label();
        infoLabel.Text = "Looking for changes...";
        infoLabel.ForeColor = Dim;
        infoLabel.AutoSize = true;
        infoLabel.BackColor = Color.Transparent;
        commitLabel = new Label();
        commitLabel.Text = "";
        commitLabel.ForeColor = Faint;
        commitLabel.AutoSize = true;
        commitLabel.BackColor = Color.Transparent;

        list = new ListView();
        list.View = View.Details;
        list.FullRowSelect = true;
        list.HideSelection = false;
        list.MultiSelect = false;
        list.BackColor = Card;
        list.ForeColor = TextC;
        list.BorderStyle = BorderStyle.None;
        list.Font = new Font("Segoe UI", 9.5f);
        list.Columns.Add("State", 78);
        list.Columns.Add("File", 700);
        list.Columns.Add("Lines", 130);
        list.SelectedIndexChanged += delegate { OnSelect(); };

        diffBox = new TextBox();
        diffBox.Multiline = true;
        diffBox.ReadOnly = true;
        diffBox.ScrollBars = ScrollBars.Both;
        diffBox.WordWrap = false;
        diffBox.BackColor = Card2;
        diffBox.ForeColor = Color.FromArgb(214, 218, 234);
        diffBox.Font = new Font("Consolas", 9.5f);
        diffBox.BorderStyle = BorderStyle.None;

        changesWrap.Controls.AddRange(new Control[] { infoLabel, commitLabel, list, diffBox });

        // build log
        buildWrap = new Panel();
        buildWrap.BackColor = Color.Transparent;
        logBox = new TextBox();
        logBox.Multiline = true;
        logBox.ReadOnly = true;
        logBox.ScrollBars = ScrollBars.Vertical;
        logBox.BackColor = Card;
        logBox.ForeColor = Color.FromArgb(214, 218, 234);
        logBox.Font = new Font("Consolas", 9.5f);
        logBox.BorderStyle = BorderStyle.None;
        buildWrap.Controls.Add(logBox);

        Controls.AddRange(new Control[] { tabStrip, hero, feedWrap, changesWrap, buildWrap, brand, tagline, statusPill, repoBtn, settingsBtn });

        Resize += delegate { LayoutAll(); };
        brand.MouseDown += delegate(object s, MouseEventArgs e) { if (e.Button == MouseButtons.Left) { ReleaseCapture(); SendMessage(Handle, 0xA1, (IntPtr) 0x2, IntPtr.Zero); } };
    }

    [System.Runtime.InteropServices.DllImport("user32.dll")]
    static extern bool ReleaseCapture();
    [System.Runtime.InteropServices.DllImport("user32.dll")]
    static extern IntPtr SendMessage(IntPtr hWnd, int msg, IntPtr wParam, IntPtr lParam);

    void PaintCard(object s, PaintEventArgs e)
    {
        var c = (Control) s;
        using (var pen = new Pen(Line))
        {
            var r = new Rectangle(0, 0, c.Width - 1, c.Height - 1);
            using (var path = Round(r, 14)) e.Graphics.DrawPath(pen, path);
        }
    }

    static GraphicsPath Round(Rectangle r, int rad)
    {
        var p = new GraphicsPath();
        int d = rad * 2;
        if (d <= 0) { p.AddRectangle(r); return p; }
        p.AddArc(r.X, r.Y, d, d, 180, 90);
        p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
        p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
        p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
        p.CloseFigure();
        return p;
    }

    void LayoutAll()
    {
        int w = ClientSize.Width, h = ClientSize.Height;
        if (w < 400 || h < 300) return;
        brand.Location = new Point(22, 14);
        tagline.Location = new Point(24, 42);
        int pillW = statusText.PreferredWidth + 46;
        statusPill.SetBounds(24 + brand.Width + tagline.Width + 22, 22, pillW, 28);
        statusDot.Location = new Point(12, 5);
        statusText.Location = new Point(30, 5);
        settingsBtn.SetBounds(w - 20 - 108, 20, 108, 34);
        repoBtn.SetBounds(settingsBtn.Left - 12 - 120, 20, 120, 34);

        int tabsY = 78;
        tabStrip.SetBounds(16, tabsY, w - 32, 40);
        int tx = 6;
        foreach (BorderlessButton b in new[] { tabFeed, tabChanges, tabBuild })
        {
            b.SetBounds(tx, 4, 128, 32);
            if (b.Parent == null) tabStrip.Controls.Add(b);
            tx += 134;
        }

        int hy = tabsY + 50;
        hero.SetBounds(20, hy, w - 40, 150);
        heroTitle.Location = new Point(24, 20);
        heroSub.Location = new Point(26, 60);
        // chips to the right on row 1
        int chipX = 24;
        int chipY = 104;
        changesChip.SetBounds(chipX, chipY, 140, 28);
        agentChip.SetBounds(chipX + 150, chipY, 170, 28);
        buildChip.SetBounds(chipX + 330, chipY, 250, 28);
        foreach (Control c in new Control[] { changesChip, agentChip, buildChip }) if (c.Parent == null) hero.Controls.Add(c);
        // push button spans the right side
        int pw = Math.Min(330, w - 40 - 380);
        pushPrimary.SetBounds(hero.Width - pw - 20, 20, pw, 78);
        refreshBtn.SetBounds(hero.Width - 120, 106, 102, 30);
        if (refreshBtn.Parent == null) hero.Controls.Add(refreshBtn);

        int bodyTop = hy + 160;
        int bodyH = h - bodyTop - 16;
        feedWrap.SetBounds(20, bodyTop, w - 40, bodyH);
        feed.SetBounds(10, 8, feedWrap.Width - 20, feedWrap.Height - 16);
        feedEmpty.Location = new Point(feedWrap.Width / 2 - feedEmpty.Width / 2, feedWrap.Height / 2 - 10);

        changesWrap.SetBounds(20, bodyTop, w - 40, bodyH);
        infoLabel.Location = new Point(4, 2);
        commitLabel.Location = new Point(4, 22);
        int listH = (int) ((bodyH - 60) * 0.42);
        list.SetBounds(0, 46, changesWrap.Width, listH);
        list.Columns[1].Width = Math.Max(200, changesWrap.Width - 78 - 130 - 28);
        diffBox.SetBounds(0, 46 + listH + 10, changesWrap.Width, bodyH - 46 - listH - 10);

        buildWrap.SetBounds(20, bodyTop, w - 40, bodyH);
        logBox.SetBounds(0, 0, buildWrap.Width, buildWrap.Height);
    }

    void ShowPage(string p)
    {
        page = p;
        feedWrap.Visible = p == "feed";
        changesWrap.Visible = p == "changes";
        buildWrap.Visible = p == "build";
        StyleTab(tabFeed, p == "feed");
        StyleTab(tabChanges, p == "changes");
        StyleTab(tabBuild, p == "build");
    }

    void StyleTab(BorderlessButton b, bool on)
    {
        b.Fill = on ? Color.FromArgb(30, 34, 50) : Ink;
        b.TextColor = on ? Color.White : Dim;
        b.Invalidate();
    }

    // ------------------------------------------------------------- activity
    void DrawFeedItem(object s, DrawItemEventArgs e)
    {
        if (e.Index < 0 || e.Index >= feed.Items.Count) return;
        object o = feed.Items[e.Index];
        var a = o as Live.Activity;
        if (a == null)
        {
            using (Brush bg = new SolidBrush(Card)) e.Graphics.FillRectangle(bg, e.Bounds);
            string t = o.ToString();
            bool day = t.StartsWith("-- ");
            using (Brush fg = new SolidBrush(day ? Accent2 : Faint))
            using (var f = new Font("Segoe UI", 8.5f, FontStyle.Bold))
                e.Graphics.DrawString(t, f, fg, e.Bounds.X + 12, e.Bounds.Y + 4);
            return;
        }
        bool hover = (e.State & DrawItemState.Selected) != 0;
        using (Brush bg = new SolidBrush(hover ? Color.FromArgb(24, 28, 42) : Card)) e.Graphics.FillRectangle(bg, e.Bounds);
        int x = e.Bounds.X + 12;
        int y = e.Bounds.Y;
        Color tagColor = a.Kind == "CLAUDE" ? Accent : a.Kind == "YOU" ? Good : a.Kind == "AGENT" ? Accent2 : Warn;
        string label = a.Kind == "FILE" ? (a.Text.StartsWith("NEW") ? "NEW" : "FILE") : a.Kind == "YOU" ? "USER" : a.Kind;
        using (Brush tag = new SolidBrush(tagColor))
        using (var tagFont = new Font("Segoe UI", 7.5f, FontStyle.Bold))
        {
            e.Graphics.DrawString(label, tagFont, tag, x, y + 6);
        }
        int tx = x + 64;
        using (Brush fg = new SolidBrush(TextC))
        using (var f = new Font("Segoe UI", 9.5f))
        {
            var size = e.Graphics.MeasureString(a.Text, f);
            var rect = new RectangleF(tx, y + 2, Math.Max(10, feed.ClientSize.Width - tx - 70), size.Height + 4);
            e.Graphics.DrawString(a.Text, f, fg, rect);
        }
        if (a.Time != DateTime.MinValue)
        {
            using (Brush fg = new SolidBrush(Faint))
            using (var f = new Font("Segoe UI", 8f))
            using (var sf = new StringFormat { Alignment = StringAlignment.Far })
                e.Graphics.DrawString(a.Time.ToString("HH:mm:ss"), f, fg, new RectangleF(feed.ClientSize.Width - 68, y + 5, 56, 16), sf);
        }
        e.DrawFocusRectangle();
    }

    HashSet<string> shownLines = new HashSet<string>();
    void TickFeed()
    {
        if (IsDisposed) return;
        try
        {
            bool changed = false;
            // 1. agents running now
            var agents = Live.AgentsNow(cfg.LiveDir);
            agentChip.Text = "Agents now: " + agents.Count;
            agentChip.TextColor = agents.Count > 0 ? Accent2 : Faint;
            agentChip.Invalidate();

            // 2. what Claude Code is saying in the newest session
            var talk = Live.ClaudeTalk(cfg.LiveDir, 40);
            if (talk.Count > 0)
            {
                foreach (var a in talk)
                {
                    string key = a.Kind + "|" + a.Time.Ticks + "|" + a.Text.GetHashCode();
                    if (shownLines.Contains(key)) continue;
                    shownLines.Add(key);
                    AddFeed(a);
                    changed = true;
                }
            }

            // 3. files the agents made or edited in the last minute
            var fresh = Live.Fresh(cfg.LiveDir);
            foreach (var c in fresh)
            {
                var a = new Live.Activity();
                a.Kind = "FILE";
                a.Text = c.State + "  " + c.Path;
                a.Time = c.Time;
                AddFeed(a);
                changed = true;
            }
            if (changed) feed.TopIndex = Math.Max(0, feed.Items.Count - 1);
            feedEmpty.Visible = feed.Items.Count == 0;
        }
        catch (Exception) { }
    }

    void AddFeed(Live.Activity a)
    {
        feed.Items.Add(a);
        while (feed.Items.Count > 400) feed.Items.RemoveAt(0);
        if (a.Time > lastActivity) lastActivity = a.Time;
        feedEmpty.Visible = false;
    }

    // ------------------------------------------------------------- updates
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
            try { BeginInvoke((Action) delegate { ApplyLive(st, ns, lg); }); } catch (Exception) { }
        });
    }

    void ApplyLive(string st, string ns, string lg)
    {
        string s = st + "|" + lg;
        bool same = s == sig;
        sig = s;
        if (!same)
        {
            lastCommit = lg;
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

            changeCount = rows.Count;
            changesChip.Text = "Changes: " + rows.Count;
            changesChip.TextColor = rows.Count > 0 ? Accent : Dim;
            changesChip.Invalidate();
            tabChanges.Text = rows.Count > 0 ? "Changes (" + rows.Count + ")" : "Changes";
            infoLabel.Text = rows.Count == 0 ? "No local changes in the live folder. Everything is committed." : rows.Count + " file(s) changed in the live folder. Click one to see its diff.";
            if (selFile != "" && selIndex < 0) { selFile = ""; selState = ""; diffBox.Text = ""; diffSig = ""; }
            UpdateHero();
        }
        RefreshDiff(!same);
    }

    void UpdateHero()
    {
        if (pushing) return;
        if (changeCount > 0)
        {
            heroTitle.Text = "Ready to push";
            heroSub.Text = changeCount + (changeCount == 1 ? " file changed. " : " files changed. ") + "Push copies the source, builds the jars and launcher, makes the GitHub release and posts the changelog.";
            heroTitle.ForeColor = Color.White;
        }
        else
        {
            heroTitle.Text = "Nothing new yet";
            heroSub.Text = "When you or an agent change a file, it shows here. Push will build the jars, publish the release and announce it on Discord.";
            heroTitle.ForeColor = Color.FromArgb(200, 204, 222);
        }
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
            try { BeginInvoke((Action) delegate { if (selFile == f && diffSig == s) diffBox.Text = text; }); } catch (Exception) { }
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

    // ----------------------------------------------------------------- push
    void StartPush()
    {
        if (pushing) return;
        pushing = true;
        pushPrimary.Enabled = false;
        pushPrimary.Text = "PUBLISHING...";
        heroTitle.Text = "Publishing v" + (changeCount > 0 ? "next" : "next");
        heroSub.Text = "Working... look at the Build log tab for every step.";
        logBox.Text = "";
        Log("Starting push...");
        ShowPage("build");
        ThreadPool.QueueUserWorkItem(delegate { RunPush(); });
    }

    void EndPush()
    {
        if (IsDisposed) return;
        try
        {
            BeginInvoke((Action) delegate
            {
                pushing = false;
                pushPrimary.Enabled = true;
                pushPrimary.Text = "PUSH  TO  GITHUB";
                sig = "";
                UpdateHero();
                KickRefresh();
            });
        }
        catch (Exception) { }
    }

    void RunPush()
    {
        int pushed = 0;
        try
        {
            string live = cfg.LiveDir, pub = cfg.PublicDir;
            if (!Directory.Exists(live) || !Directory.Exists(pub)) { Log("Folder not found. Open Settings and check the folders."); return; }

            Log("Reading the old changelog...");
            string clPath = Path.Combine(pub, "changelog.json");
            string oldJson = File.Exists(clPath) ? File.ReadAllText(clPath) : "";

            Log("Copying the live source to the GitHub copy (skips build output and secrets)...");
            string rcArgs = "\"" + live + "\" \"" + pub + "\" /MIR /XD .git build dist run backup old .gradle config saves screenshots crash-reports logs node_modules .idea .vscode .claude .freebuff /XF .git clientid.txt *.log *.dat accounts.json settings.json changelog.json hs_err_pid* PLAN.md *.blend1 /NFL /NDL /NJH /NJS /NP";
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
                    pushed = 1;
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
                string shFile = Dist.ShPath();
                var br = Shell.Run(shFile, "launcher/build.sh", pub, 1200000, null);
                try { if (File.Exists(idPub)) File.Delete(idPub); } catch (Exception) { }
                RestoreVersionFiles(pub);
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
                try { RestoreVersionFiles(pub); } catch (Exception) { }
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
            pushed = 2;
        }
        catch (Exception ex) { Log("Error: " + ex.Message); }
        finally
        {
            SetBuildState(pushed == 2 ? "Good" : pushed == 1 ? "Pushed" : "Check log", pushed == 2 ? Good : Warn);
            EndPush();
        }
    }

    static void RestoreVersionFiles(string pub)
    {
        Shell.Git(pub, "checkout -- launcher/Core.cs launcher/build.sh gradle.properties versions/26.1.2/gradle.properties versions/26.2/gradle.properties versions/26.3/gradle.properties", 20000);
    }

    void SetBuildState(string what, Color col)
    {
        if (IsDisposed) return;
        try { BeginInvoke((Action) delegate { buildChip.Text = "Last build: " + what; buildChip.TextColor = col; buildChip.Invalidate(); }); } catch (Exception) { }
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
        if (e.TryGetValue("changes", out ch) && ch is System.Collections.IList) foreach (object o in (System.Collections.IList) ch) changes.Add(o == null ? "" : o.ToString());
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
            var req = (System.Net.HttpWebRequest) System.Net.WebRequest.Create(cfg.Webhook.Trim());
            req.Method = "POST";
            req.ContentType = "application/json";
            req.Timeout = 20000;
            byte[] data = Encoding.UTF8.GetBytes(json);
            using (var st = req.GetRequestStream()) st.Write(data, 0, data.Length);
            using (var resp = (System.Net.HttpWebResponse) req.GetResponse())
            {
                int code = (int) resp.StatusCode;
                if (code < 200 || code > 299) return "Discord answered " + code + ". The announcement was not sent.";
            }
            cfg.LastAnnouncedSha = sha;
            Settings.Save(cfg);
            return "Discord announcement sent.";
        }
        catch (System.Net.WebException ex)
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
            if (InvokeRequired) BeginInvoke((Action) delegate { AppendLog(line); });
            else AppendLog(line);
        }
        catch (Exception) { }
    }

    void AppendLog(string line)
    {
        try { logBox.AppendText(line + "\r\n"); } catch (Exception) { }
    }

    static string Clean(string s)
    {
        if (s == null) return "";
        s = s.Replace("\r", " ").Replace("\n", " ").Trim();
        return s.Length > 400 ? s.Substring(0, 400) : s;
    }
}

// ---------------------------------------------------------------- controls

/// A flat rounded button that looks modern instead of a default Windows button.
class BorderlessButton : Button
{
    public Color Fill = Color.FromArgb(26, 30, 44);
    public Color TextColor = Color.FromArgb(210, 214, 232);
    bool hover;

    public BorderlessButton(string text, Color fill, Color textColor, EventHandler onClick)
    {
        Text = text;
        Fill = fill;
        TextColor = textColor;
        FlatStyle = FlatStyle.Flat;
        FlatAppearance.BorderSize = 0;
        FlatAppearance.MouseOverBackColor = fill;
        FlatAppearance.MouseDownBackColor = fill;
        BackColor = fill;
        ForeColor = textColor;
        Font = new Font("Segoe UI", 9f, FontStyle.Bold);
        Cursor = Cursors.Hand;
        TabStop = false;
        SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw | ControlStyles.SupportsTransparentBackColor, true);
        if (onClick != null) Click += onClick;
        MouseEnter += delegate { hover = true; Invalidate(); };
        MouseLeave += delegate { hover = false; Invalidate(); };
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        Graphics g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        Color fill = Enabled ? (hover ? Lighten(Fill, 14) : Fill) : Color.FromArgb(24, 26, 34);
        using (var path = RoundRect(new Rectangle(0, 0, Width - 1, Height - 1), Height / 2))
        using (var b = new SolidBrush(fill))
            g.FillPath(b, path);
        using (var f = new Font(Font, FontStyle.Bold))
        using (var tb = new SolidBrush(Enabled ? TextColor : Color.FromArgb(90, 94, 110)))
        using (var sf = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center, Trimming = StringTrimming.EllipsisCharacter, FormatFlags = StringFormatFlags.NoWrap })
            g.DrawString(Text, f, tb, new RectangleF(2, 0, Width - 4, Height), sf);
    }

    static Color Lighten(Color c, int by)
    {
        return Color.FromArgb(255, Math.Min(255, c.R + by), Math.Min(255, c.G + by), Math.Min(255, c.B + by));
    }

    public static GraphicsPath RoundRect(Rectangle r, int rad)
    {
        var p = new GraphicsPath();
        int d = Math.Min(rad * 2, Math.Min(r.Width, r.Height));
        if (d <= 0) { p.AddRectangle(r); return p; }
        p.AddArc(r.X, r.Y, d, d, 180, 90);
        p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
        p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
        p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
        p.CloseFigure();
        return p;
    }
}

/// The push button: big rounded button with a gradient and a soft glow.
class RoundButton : Button
{
    Color a = Color.FromArgb(76, 224, 255), b = Color.FromArgb(163, 123, 255);
    bool hover;
    public RoundButton()
    {
        FlatStyle = FlatStyle.Flat;
        FlatAppearance.BorderSize = 0;
        BackColor = Color.FromArgb(17, 19, 27);
        ForeColor = Color.FromArgb(6, 10, 18);
        Font = new Font("Segoe UI", 12.5f, FontStyle.Bold);
        Cursor = Cursors.Hand;
        TabStop = true;
        SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw | ControlStyles.SupportsTransparentBackColor, true);
        MouseEnter += delegate { hover = true; Invalidate(); };
        MouseLeave += delegate { hover = false; Invalidate(); };
    }

    public void Palette(Color c1, Color c2) { a = c1; b = c2; }

    protected override void OnPaint(PaintEventArgs e)
    {
        Graphics g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.Clear(Parent != null ? Parent.BackColor : BackColor);
        Rectangle r = new Rectangle(0, 0, Width - 1, Height - 1);
        using (var path = BorderlessButton.RoundRect(r, 22))
        {
            if (!Enabled)
            {
                using (var br = new SolidBrush(Color.FromArgb(36, 40, 56))) g.FillPath(br, path);
            }
            else
            {
                using (var lg = new LinearGradientBrush(new Rectangle(0, 0, Width, Height), a, b, 0f))
                    g.FillPath(lg, path);
                if (hover)
                {
                    using (var hl = new SolidBrush(Color.FromArgb(40, 255, 255, 255)))
                        g.FillPath(hl, path);
                }
            }
        }
        using (var tb = new SolidBrush(Enabled ? ForeColor : Color.FromArgb(120, 126, 150)))
        using (var sf = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center })
            g.DrawString(Text, Font, tb, new RectangleF(0, 0, Width, Height), sf);
    }
}

/// A rounded card with a soft gradient background.
class GlassPanel : Panel
{
    public GlassPanel()
    {
        SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw | ControlStyles.UserPaint, true);
        BackColor = Color.FromArgb(17, 19, 27);
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        Graphics g = e.Graphics;
        g.Clear(BackColor);
        g.SmoothingMode = SmoothingMode.AntiAlias;
        Rectangle r = new Rectangle(0, 0, Width - 1, Height - 1);
        using (var path = BorderlessButton.RoundRect(r, 18))
        {
            using (var lg = new LinearGradientBrush(new Rectangle(0, 0, Math.Max(1, Width), Math.Max(1, Height)), Color.FromArgb(22, 25, 38), Color.FromArgb(12, 14, 22), 25f))
                g.FillPath(lg, path);
            // a faint accent glow in the top-right corner
            using (var glow = new SolidBrush(Color.FromArgb(26, 76, 224, 255)))
                g.FillEllipse(glow, Width - 300, -120, 420, 260);
            using (var pen = new Pen(Color.FromArgb(42, 46, 66)))
                g.DrawPath(pen, path);
        }
    }
}
