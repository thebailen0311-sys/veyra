// Buffy Voice - local voice control for Windows with a visible transcript.
// Hears you (records from the chosen mic, then Whisper if a key is set, else Windows speech recognition),
// talks back (Windows TTS), moves the real cursor, clicks, types, scrolls, presses keys, opens apps.
// F9 = talk, F10 = continuous listening. Click the TALK button to talk too.
// Optional AI brain: put "apikey=sk-..." in %APPDATA%\BuffyVoice\settings.txt
using System;
using System.Collections;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Globalization;
using System.IO;
using System.Net;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;

namespace BuffyVoice
{
    static class Native
    {
        [DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
        [DllImport("user32.dll")] public static extern void mouse_event(uint flags, uint dx, uint dy, int data, UIntPtr extra);
        [DllImport("user32.dll")] public static extern void keybd_event(byte vk, byte scan, uint flags, UIntPtr extra);
        [DllImport("user32.dll")] public static extern bool RegisterHotKey(IntPtr hwnd, int id, uint mods, uint vk);
        [DllImport("user32.dll")] public static extern bool UnregisterHotKey(IntPtr hwnd, int id);
        public const uint LEFTDOWN = 0x2, LEFTUP = 0x4, RIGHTDOWN = 0x8, RIGHTUP = 0x10, MIDDLEDOWN = 0x20, MIDDLEUP = 0x40, WHEEL = 0x800;
        public const byte VK_LWIN = 0x5B, VK_UP = 0x26, VK_DOWN = 0x28, VK_LEFT = 0x25, VK_RIGHT = 0x27, VK_D = 0x44;
        public static void Click(uint down, uint up) { mouse_event(down, 0, 0, 0, UIntPtr.Zero); Thread.Sleep(30); mouse_event(up, 0, 0, 0, UIntPtr.Zero); }
        public static void Wheel(int notches) { mouse_event(WHEEL, 0, 0, notches * 120, UIntPtr.Zero); }
        public static void WinKey(byte vk)
        {
            keybd_event(VK_LWIN, 0, 0, UIntPtr.Zero); keybd_event(vk, 0, 0, UIntPtr.Zero);
            keybd_event(vk, 0, 2, UIntPtr.Zero); keybd_event(VK_LWIN, 0, 2, UIntPtr.Zero);
        }
    }

    // Records raw PCM from a chosen microphone with winmm. Stops early after speech + silence.
    static class Recorder
    {
        [DllImport("winmm.dll")] static extern uint waveInGetNumDevs();
        [DllImport("winmm.dll", CharSet = CharSet.Ansi)] static extern uint waveInGetDevCaps(UIntPtr id, IntPtr caps, uint size);
        [DllImport("winmm.dll")] static extern uint waveInOpen(out IntPtr hwi, UIntPtr device, ref WAVEFORMATEX fmt, IntPtr callback, IntPtr inst, uint flags);
        [DllImport("winmm.dll")] static extern uint waveInPrepareHeader(IntPtr hwi, IntPtr hdr, uint size);
        [DllImport("winmm.dll")] static extern uint waveInUnprepareHeader(IntPtr hwi, IntPtr hdr, uint size);
        [DllImport("winmm.dll")] static extern uint waveInAddBuffer(IntPtr hwi, IntPtr hdr, uint size);
        [DllImport("winmm.dll")] static extern uint waveInStart(IntPtr hwi);
        [DllImport("winmm.dll")] static extern uint waveInReset(IntPtr hwi);
        [DllImport("winmm.dll")] static extern uint waveInClose(IntPtr hwi);
        [DllImport("winmm.dll")] static extern uint waveInGetPosition(IntPtr hwi, byte[] pos, uint size);

        [StructLayout(LayoutKind.Sequential)]
        struct WAVEFORMATEX { public ushort wFormatTag, nChannels; public uint nSamplesPerSec, nAvgBytesPerSec; public ushort nBlockAlign, wBitsPerSample, cbSize; }
        [StructLayout(LayoutKind.Sequential)]
        struct WAVEHDR { public IntPtr lpData; public uint dwBufferLength, dwBytesRecorded; public IntPtr dwUser; public uint dwFlags, dwLoops; public IntPtr lpNext, lpReserved; }
        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Ansi)]
        struct WAVEINCAPS { public ushort wMid, wPid; public uint vDriverVersion; [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)] public string szPname; public uint dwFormats; public ushort wChannels, wReserved1; }

        public const int RATE = 16000;

        public static List<string> Devices()
        {
            List<string> list = new List<string>();
            try
            {
                uint n = waveInGetNumDevs();
                int size = Marshal.SizeOf(typeof(WAVEINCAPS));
                for (uint i = 0; i < n; i++)
                {
                    IntPtr p = Marshal.AllocHGlobal(size);
                    try
                    {
                        if (waveInGetDevCaps(new UIntPtr(i), p, (uint)size) == 0)
                        {
                            WAVEINCAPS c = (WAVEINCAPS)Marshal.PtrToStructure(p, typeof(WAVEINCAPS));
                            list.Add((c.szPname ?? ("mic " + i)).Trim());
                        }
                    }
                    finally { Marshal.FreeHGlobal(p); }
                }
            }
            catch { }
            return list;
        }

        // deviceIndex: -1 = Windows default mic. Returns PCM 16 kHz mono 16-bit (may be empty).
        public static byte[] Record(int deviceIndex, int maxMs, bool stopOnSilence, out bool voiceHeard, out string error)
        {
            voiceHeard = false; error = null;
            IntPtr hwi = IntPtr.Zero, pData = IntPtr.Zero, pHdr = IntPtr.Zero;
            try
            {
                WAVEFORMATEX fmt = new WAVEFORMATEX();
                fmt.wFormatTag = 1; fmt.nChannels = 1; fmt.nSamplesPerSec = RATE; fmt.wBitsPerSample = 16;
                fmt.nBlockAlign = 2; fmt.nAvgBytesPerSec = RATE * 2; fmt.cbSize = 0;
                UIntPtr dev = deviceIndex < 0 ? new UIntPtr(0xFFFFFFFF) : new UIntPtr((uint)deviceIndex);
                uint r = waveInOpen(out hwi, dev, ref fmt, IntPtr.Zero, IntPtr.Zero, 0);
                if (r != 0) { error = "cannot open mic (error " + r + ")"; return new byte[0]; }

                int maxBytes = (RATE * 2) * (maxMs / 1000 + 1);
                pData = Marshal.AllocHGlobal(maxBytes);
                byte[] silence = new byte[maxBytes]; // zeroed by default
                Marshal.Copy(silence, 0, pData, maxBytes);
                WAVEHDR hdr = new WAVEHDR();
                hdr.lpData = pData; hdr.dwBufferLength = (uint)maxBytes;
                pHdr = Marshal.AllocHGlobal(Marshal.SizeOf(typeof(WAVEHDR)));
                Marshal.StructureToPtr(hdr, pHdr, false);
                waveInPrepareHeader(hwi, pHdr, (uint)Marshal.SizeOf(typeof(WAVEHDR)));
                waveInAddBuffer(hwi, pHdr, (uint)Marshal.SizeOf(typeof(WAVEHDR)));
                waveInStart(hwi);

                Stopwatch sw = Stopwatch.StartNew();
                long lastVoice = -1, firstVoice = -1;
                byte[] posBuf = new byte[8];
                byte[] block = new byte[1600]; // 50 ms
                int scanned = 0;
                while (sw.ElapsedMilliseconds < maxMs)
                {
                    Thread.Sleep(50);
                    waveInGetPosition(hwi, posBuf, 4);
                    int bytesNow = BitConverter.ToInt32(posBuf, 0);
                    if (bytesNow > maxBytes) bytesNow = maxBytes;
                    if (bytesNow > scanned)
                    {
                        int chunk = bytesNow - scanned; if (chunk > block.Length) chunk = block.Length;
                        Marshal.Copy(new IntPtr(pData.ToInt64() + scanned), block, 0, chunk);
                        int peak = 0;
                        for (int i = 0; i + 1 < chunk; i += 2) { int v = Math.Abs((int)BitConverter.ToInt16(block, i)); if (v > peak) peak = v; }
                        if (peak > 420)
                        {
                            voiceHeard = true;
                            if (firstVoice < 0) firstVoice = sw.ElapsedMilliseconds;
                            lastVoice = sw.ElapsedMilliseconds;
                        }
                        scanned = bytesNow;
                        if (stopOnSilence && voiceHeard && sw.ElapsedMilliseconds - lastVoice > 900) break;
                    }
                }
                waveInReset(hwi);
                waveInGetPosition(hwi, posBuf, 4);
                int total = BitConverter.ToInt32(posBuf, 0) + 200; // small tail
                if (total > maxBytes) total = maxBytes;
                byte[] pcm = new byte[total];
                Marshal.Copy(pData, pcm, 0, total);
                if (firstVoice >= 0)
                {
                    int start = (int)(firstVoice * RATE * 2 / 1000) - 3200; if (start < 0) start = 0;
                    int end = (int)(lastVoice * RATE * 2 / 1000) + 3200; if (end > pcm.Length) end = pcm.Length;
                    if (end > start) { byte[] cut = new byte[end - start]; Buffer.BlockCopy(pcm, start, cut, 0, end - start); pcm = cut; }
                }
                return pcm;
            }
            catch (Exception ex) { error = ex.Message; return new byte[0]; }
            finally
            {
                try { if (hwi != IntPtr.Zero) { if (pHdr != IntPtr.Zero) waveInUnprepareHeader(hwi, pHdr, (uint)Marshal.SizeOf(typeof(WAVEHDR))); waveInClose(hwi); } } catch { }
                if (pHdr != IntPtr.Zero) Marshal.FreeHGlobal(pHdr);
                if (pData != IntPtr.Zero) Marshal.FreeHGlobal(pData);
            }
        }

        public static byte[] ToWav(byte[] pcm)
        {
            MemoryStream ms = new MemoryStream();
            BinaryWriter w = new BinaryWriter(ms);
            w.Write(Encoding.ASCII.GetBytes("RIFF")); w.Write(36 + pcm.Length); w.Write(Encoding.ASCII.GetBytes("WAVE"));
            w.Write(Encoding.ASCII.GetBytes("fmt ")); w.Write(16); w.Write((short)1); w.Write((short)1);
            w.Write(RATE); w.Write(RATE * 2); w.Write((short)2); w.Write((short)16);
            w.Write(Encoding.ASCII.GetBytes("data")); w.Write(pcm.Length); w.Write(pcm);
            w.Flush();
            return ms.ToArray();
        }
    }

    // Big visible cursor drawn on top of everything. Click-through, never takes focus.
    class BigCursor : Form
    {
        Rectangle lastPos = Rectangle.Empty;
        public BigCursor()
        {
            FormBorderStyle = FormBorderStyle.None; ShowInTaskbar = false; TopMost = true;
            StartPosition = FormStartPosition.Manual; Size = new Size(72, 72);
            BackColor = Color.Magenta; TransparencyKey = Color.Magenta;
            DoubleBuffered = true;
            Location = new Point(-200, -200);
        }
        protected override bool ShowWithoutActivation { get { return true; } }
        protected override CreateParams CreateParams
        {
            get
            {
                CreateParams cp = base.CreateParams;
                cp.ExStyle |= 0x20 | 0x80 | 0x08000000; // transparent + toolwindow + noactivate
                return cp;
            }
        }
        public void Follow()
        {
            Point p = Cursor.Position;
            if (p.X != lastPos.X || p.Y != lastPos.Y) { lastPos = new Rectangle(p.X, p.Y, 1, 1); Location = new Point(p.X - 1, p.Y - 1); }
        }
        protected override void OnPaint(PaintEventArgs e)
        {
            Graphics g = e.Graphics; g.SmoothingMode = SmoothingMode.AntiAlias;
            using (Pen ring = new Pen(Color.FromArgb(255, 70, 85), 2.5f)) g.DrawEllipse(ring, 3, 3, 15, 15);
            float s = 3.0f;
            PointF[] pts = new PointF[] {
                new PointF(0, 0), new PointF(0, 17*s), new PointF(4.2f*s, 13.2f*s), new PointF(7.6f*s, 20.5f*s),
                new PointF(10.6f*s, 19.2f*s), new PointF(7.2f*s, 12.2f*s), new PointF(12.2f*s, 12.2f*s)
            };
            using (SolidBrush fill = new SolidBrush(Color.White)) g.FillPolygon(fill, pts);
            using (Pen outline = new Pen(Color.FromArgb(255, 70, 85), 2f)) { outline.LineJoin = LineJoin.Round; g.DrawPolygon(outline, pts); }
        }
    }

    // Text to speech, one line at a time.
    class Speech
    {
        System.Speech.Synthesis.SpeechSynthesizer synth = new System.Speech.Synthesis.SpeechSynthesizer();
        public Speech()
        {
            try { synth.SelectVoice("Microsoft Zira Desktop"); } catch { }
            synth.Rate = 1;
        }
        public void Speak(string text) { try { synth.SpeakAsyncCancelAll(); synth.SpeakAsync(text); } catch { } }
        public void Stop() { try { synth.SpeakAsyncCancelAll(); } catch { } }
        public bool Speaking { get { try { return synth.State == System.Speech.Synthesis.SynthesizerState.Speaking; } catch { return false; } } }
        public void WaitIdle() { try { while (synth.State == System.Speech.Synthesis.SynthesizerState.Speaking) Thread.Sleep(60); } catch { } }
    }

    // Local settings file: %APPDATA%\BuffyVoice\settings.txt  (key=value lines)
    static class Settings
    {
        public static string Mic = "-1", ApiKey = "", Model = "gpt-4o-mini", VoiceReply = "1";
        static string FilePath { get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "BuffyVoice", "settings.txt"); } }
        public static void Load()
        {
            try
            {
                if (!File.Exists(FilePath)) { Save(); return; }
                foreach (string line in File.ReadAllLines(FilePath))
                {
                    int i = line.IndexOf('='); if (i <= 0) continue;
                    string k = line.Substring(0, i).Trim().ToLowerInvariant(), v = line.Substring(i + 1).Trim();
                    if (k == "mic") Mic = v; else if (k == "apikey") ApiKey = v; else if (k == "model") Model = v; else if (k == "voicereply") VoiceReply = v;
                }
            }
            catch { }
        }
        public static void Save()
        {
            try
            {
                Directory.CreateDirectory(Path.GetDirectoryName(FilePath));
                File.WriteAllLines(FilePath, new string[] { "mic=" + Mic, "apikey=" + ApiKey, "model=" + Model, "voicereply=" + VoiceReply });
            }
            catch { }
        }
    }

    // The AI brain: Whisper for hearing, chat model for answering. Needs an OpenAI API key.
    static class Brain
    {
        public static void Init() { try { ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072; } catch { } }
        public static bool HasKey { get { return Settings.ApiKey != null && Settings.ApiKey.Trim().Length > 10; } }

        static string Post(string url, string contentType, byte[] body, int timeoutMs)
        {
            HttpWebRequest req = (HttpWebRequest)WebRequest.Create(url);
            req.Method = "POST"; req.ContentType = contentType; req.Timeout = timeoutMs; req.ReadWriteTimeout = timeoutMs;
            req.Headers["Authorization"] = "Bearer " + Settings.ApiKey.Trim();
            req.ContentLength = body.Length;
            using (Stream s = req.GetRequestStream()) s.Write(body, 0, body.Length);
            using (HttpWebResponse resp = (HttpWebResponse)req.GetResponse())
            using (StreamReader sr = new StreamReader(resp.GetResponseStream(), Encoding.UTF8))
                return sr.ReadToEnd();
        }

        static string ErrText(WebException we)
        {
            try
            {
                using (StreamReader sr = new StreamReader(we.Response.GetResponseStream())) { string b = sr.ReadToEnd(); return "HTTP " + (int)we.Response.ToString().Length + " " + (b.Length > 200 ? b.Substring(0, 200) : b); }
            }
            catch { return we.Message; }
        }

        public static string Transcribe(byte[] wav)
        {
            string boundary = "----buffy" + DateTime.Now.Ticks.ToString("x");
            MemoryStream ms = new MemoryStream();
            Action<string> w = delegate(string s) { byte[] b = Encoding.UTF8.GetBytes(s); ms.Write(b, 0, b.Length); };
            w("--" + boundary + "\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\nwhisper-1\r\n");
            w("--" + boundary + "\r\nContent-Disposition: form-data; name=\"response_format\"\r\n\r\njson\r\n");
            w("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n");
            ms.Write(wav, 0, wav.Length);
            w("\r\n--" + boundary + "--\r\n");
            try
            {
                string json = Post("https://api.openai.com/v1/audio/transcriptions", "multipart/form-data; boundary=" + boundary, ms.ToArray(), 40000);
                Dictionary<string, object> d = new JavaScriptSerializer().Deserialize<Dictionary<string, object>>(json);
                object t; if (d.TryGetValue("text", out t) && t != null) return t.ToString().Trim();
                return "";
            }
            catch (WebException we) { return "__ERR__" + ErrText(we); }
            catch (Exception ex) { return "__ERR__" + ex.Message; }
        }

        static List<Dictionary<string, object>> history = new List<Dictionary<string, object>>();
        public static string Ask(string userText)
        {
            try
            {
                JavaScriptSerializer js = new JavaScriptSerializer();
                List<object> msgs = new List<object>();
                msgs.Add(new Dictionary<string, object> { { "role", "system" }, { "content", "You are Buffy, a friendly voice assistant that runs on the user's Windows PC and can control the mouse, keyboard and apps. The user is talking out loud, so keep every answer to 1 or 2 short, plain sentences. No lists, no markdown, no emoji." } });
                foreach (Dictionary<string, object> h in history) msgs.Add(h);
                msgs.Add(new Dictionary<string, object> { { "role", "user" }, { "content", userText } });
                Dictionary<string, object> body = new Dictionary<string, object> { { "model", Settings.Model }, { "messages", msgs }, { "max_tokens", 160 } };
                string json = Post("https://api.openai.com/v1/chat/completions", "application/json", Encoding.UTF8.GetBytes(js.Serialize(body)), 40000);
                Dictionary<string, object> d = js.Deserialize<Dictionary<string, object>>(json);
                ArrayList choices = d["choices"] as ArrayList;
                Dictionary<string, object> c0 = choices[0] as Dictionary<string, object>;
                Dictionary<string, object> msg = c0["message"] as Dictionary<string, object>;
                string answer = (msg["content"] ?? "").ToString().Trim();
                history.Add(new Dictionary<string, object> { { "role", "user" }, { "content", userText } });
                history.Add(new Dictionary<string, object> { { "role", "assistant" }, { "content", answer } });
                while (history.Count > 10) history.RemoveAt(0);
                return answer;
            }
            catch (WebException we) { return "__ERR__" + ErrText(we); }
            catch (Exception ex) { return "__ERR__" + ex.Message; }
        }
    }

    // Does the actual PC actions. Returns what it did, or "unknown: <text>" when it does not know the phrase.
    static class Actions
    {
        public static Speech speech;
        public static Action<string> log;

        static readonly Dictionary<string, string> Keys = new Dictionary<string, string>
        {
            {"enter","{ENTER}"},{"return","{ENTER}"},{"escape","{ESC}"},{"esc","{ESC}"},{"tab","{TAB}"},
            {"backspace","{BACKSPACE}"},{"delete","{DEL}"},{"del","{DEL}"},{"space"," "},
            {"up","{UP}"},{"down","{DOWN}"},{"left","{LEFT}"},{"right","{RIGHT}"},
            {"home","{HOME}"},{"end","{END}"},{"pageup","{PGUP}"},{"pagedown","{PGDN}"},
            {"page up","{PGUP}"},{"page down","{PGDN}"},{"insert","{INSERT}"},
            {"f1","{F1}"},{"f2","{F2}"},{"f3","{F3}"},{"f4","{F4}"},{"f5","{F5}"},{"f6","{F6}"},
            {"f7","{F7}"},{"f8","{F8}"},{"f9","{F9}"},{"f10","{F10}"},{"f11","{F11}"},{"f12","{F12}"},
            {"minus","-"},{"plus","+"},{"comma",","},{"period","."},{"slash","/"},{"semicolon",";"},
            {"quote","'"},{"backslash","\\"},{"backtick","`"},{"bracket","["}
        };

        static readonly Dictionary<string, string> Apps = new Dictionary<string, string>
        {
            {"notepad","notepad.exe"},{"calculator","calc.exe"},{"calc","calc.exe"},{"paint","mspaint.exe"},
            {"settings","ms-settings:"},{"store","ms-windows-store:"},{"explorer","explorer.exe"},
            {"file explorer","explorer.exe"},{"files","explorer.exe"},{"chrome","chrome.exe"},
            {"google chrome","chrome.exe"},{"edge","msedge.exe"},{"steam","steam.exe"},{"spotify","spotify.exe"},
            {"cmd","cmd.exe"},{"command prompt","cmd.exe"},{"terminal","wt.exe"},{"powershell","powershell.exe"},
            {"task manager","taskmgr.exe"},{"discord","discord.exe"},{"code","code.cmd"},
            {"vs code","code.cmd"},{"vscode","code.cmd"},{"github","https://github.com/thebailen0311-sys/veyra"},
            {"prism","PrismLauncher.exe"},{"lunar","lunarclient.exe"},{"docker","Docker Desktop.exe"}
        };

        public static string Run(string raw)
        {
            if (raw == null) return "";
            string t = raw.Trim().Trim('.', '!', '?', ' ');
            if (t.Length == 0) return "";
            string low = t.ToLowerInvariant();
            Match m;

            if ((m = Regex.Match(t, @"^(?:say|speak|tell me)\s+(.+)", RegexOptions.IgnoreCase)).Success)
            { Say(m.Groups[1].Value); return "said it"; }
            if (Regex.IsMatch(low, @"\b(what('s| is)? the time|what time is it|time please)\b"))
            { string s = "It is " + DateTime.Now.ToString("h:mm tt") + "."; Say(s); return s; }
            if (Regex.IsMatch(low, @"^(stop|quiet|shut up|be quiet)$"))
            { if (speech != null) speech.Stop(); return "quiet"; }
            if (Regex.IsMatch(low, @"\b(exit buffy|quit buffy|close buffy|shut down buffy)\b"))
            { Say("Bye."); if (log != null) log("__EXIT__"); return "bye"; }

            // mouse
            if (Regex.IsMatch(low, @"^(double ?click|double left click)\b"))
            { Native.Click(Native.LEFTDOWN, Native.LEFTUP); Thread.Sleep(90); Native.Click(Native.LEFTDOWN, Native.LEFTUP); return "double click at " + Cursor.Position; }
            if (Regex.IsMatch(low, @"^(right ?click|click right)\b"))
            { Native.Click(Native.RIGHTDOWN, Native.RIGHTUP); return "right click at " + Cursor.Position; }
            if (Regex.IsMatch(low, @"^(middle ?click|click middle)\b"))
            { Native.Click(Native.MIDDLEDOWN, Native.MIDDLEUP); return "middle click at " + Cursor.Position; }
            if (Regex.IsMatch(low, @"^(click|left ?click|click left)\b"))
            { Native.Click(Native.LEFTDOWN, Native.LEFTUP); return "click at " + Cursor.Position; }
            if ((m = Regex.Match(low, @"^(?:move|go)(?: the)?(?: mouse| cursor)?\s+(up|down|left|right)(?:\s+(\d+))?")).Success)
            {
                int n = m.Groups[2].Success ? int.Parse(m.Groups[2].Value) : 200;
                if (n > 3000) n = 3000;
                Point p = Cursor.Position; string d = m.Groups[1].Value; int x = p.X, y = p.Y;
                if (d == "up") { y -= n; } else if (d == "down") { y += n; } else if (d == "left") { x -= n; } else { x += n; }
                Native.SetCursorPos(x, y); return "moved mouse " + d + " " + n;
            }
            if ((m = Regex.Match(low, @"^scroll\s+(up|down)(?:\s+(\d+))?")).Success)
            {
                int n = m.Groups[2].Success ? int.Parse(m.Groups[2].Value) : 3; if (n > 50) n = 50;
                Native.Wheel(m.Groups[1].Value == "up" ? n : -n); return "scrolled " + m.Groups[1].Value + " " + n;
            }

            // keyboard
            if ((m = Regex.Match(t, @"^(?:type|write)\s+(.+)", RegexOptions.IgnoreCase)).Success)
            {
                string text = m.Groups[1].Value;
                try { Clipboard.SetText(text); Thread.Sleep(150); SendKeys.SendWait("^v"); return "typed: " + text; }
                catch (Exception ex) { return "could not type: " + ex.Message; }
            }
            if ((m = Regex.Match(low, @"^(?:press|hit|tap)\s+(.+)")).Success)
            {
                string spec = SendKeysFor(m.Groups[1].Value.Trim());
                if (spec == null) return "unknown key: " + m.Groups[1].Value;
                SendKeys.SendWait(spec); return "pressed " + m.Groups[1].Value;
            }

            // windows
            if (Regex.IsMatch(low, @"^(close (this|the )?(window|app)|close it|close window)\b"))
            { SendKeys.SendWait("%{F4}"); return "closed the window"; }
            if (Regex.IsMatch(low, @"^(switch|next)( window| app| tab)?\b") || low == "alt tab")
            { SendKeys.SendWait("%{TAB}"); return "switched window"; }
            if (Regex.IsMatch(low, @"^(minimize (all|everything)|show desktop)"))
            { Native.WinKey(Native.VK_D); return "showed the desktop"; }
            if (Regex.IsMatch(low, @"^(maximize|maximise)( window| this)?$"))
            { Native.WinKey(Native.VK_UP); return "maximized the window"; }
            if (Regex.IsMatch(low, @"^(snap|move) (window |it )?left$"))
            { Native.WinKey(Native.VK_LEFT); return "snapped left"; }
            if (Regex.IsMatch(low, @"^(snap|move) (window |it )?right$"))
            { Native.WinKey(Native.VK_RIGHT); return "snapped right"; }

            // apps
            if ((m = Regex.Match(t, @"^(?:open|launch|start|run)\s+(.+)", RegexOptions.IgnoreCase)).Success)
            {
                string name = m.Groups[1].Value.Trim().ToLowerInvariant();
                string target;
                if (Apps.TryGetValue(name, out target))
                {
                    try { Process.Start(new ProcessStartInfo(target) { UseShellExecute = true }); return "opened " + name; }
                    catch (Exception ex) { return "could not open " + name + ": " + ex.Message; }
                }
                try
                {
                    SendKeys.SendWait("^{ESC}"); Thread.Sleep(500);
                    SendKeys.SendWait(EscapeSendKeys(m.Groups[1].Value.Trim())); Thread.Sleep(600);
                    SendKeys.SendWait("{ENTER}"); return "searched start menu for " + name;
                }
                catch (Exception ex) { return "could not open " + name + ": " + ex.Message; }
            }

            return "unknown: " + t;
        }

        static string EscapeSendKeys(string s)
        {
            StringBuilder sb = new StringBuilder();
            foreach (char c in s)
            {
                if (c == '+' || c == '^' || c == '%' || c == '~' || c == '(' || c == ')' || c == '{' || c == '}' || c == '[' || c == ']') sb.Append('{').Append(c).Append('}');
                else sb.Append(c);
            }
            return sb.ToString();
        }

        static string SendKeysFor(string phrase)
        {
            string[] words = phrase.Split(new char[] { ' ' }, StringSplitOptions.RemoveEmptyEntries);
            string mods = "";
            for (int i = 0; i < words.Length; i++)
            {
                string w = words[i].ToLowerInvariant();
                if (w == "ctrl" || w == "control") { mods += "^"; continue; }
                if (w == "alt") { mods += "%"; continue; }
                if (w == "shift") { mods += "+"; continue; }
                if (w == "win" || w == "windows" || w == "super")
                {
                    if (i + 1 < words.Length)
                    {
                        string k = words[i + 1].ToLowerInvariant();
                        byte vk = k == "up" ? Native.VK_UP : k == "down" ? Native.VK_DOWN : k == "left" ? Native.VK_LEFT : k == "right" ? Native.VK_RIGHT : (byte)0;
                        if (vk != 0) { Native.WinKey(vk); return ""; }
                    }
                    return null;
                }
                string code;
                if (Keys.TryGetValue(w, out code)) return mods + code;
                if (w.Length == 1) return mods + w;
            }
            return null;
        }

        static void Say(string s) { if (speech != null) speech.Speak(s); }
    }

    class BuffyForm : Form
    {
        const int HOT_TALK = 1, HOT_CONT = 2;
        Label title, status, hint;
        TextBox logBox;
        ComboBox micBox;
        Button talkBtn;
        Speech speech;
        System.Speech.Recognition.SpeechRecognitionEngine rec;
        bool continuous = false, busy = false;
        int runningTask = -1;
        BigCursor cursor;
        System.Windows.Forms.Timer follow;

        public BuffyForm()
        {
            Text = "Buffy Voice"; FormBorderStyle = FormBorderStyle.FixedSingle; MaximizeBox = false;
            StartPosition = FormStartPosition.Manual; TopMost = true;
            Size = new Size(600, 420);
            Rectangle wa = Screen.PrimaryScreen.WorkingArea;
            Location = new Point(wa.Right - Width - 14, wa.Top + 14);
            BackColor = Color.FromArgb(12, 12, 13); ForeColor = Color.FromArgb(235, 238, 245);
            Font = new Font("Segoe UI", 9.5f);

            title = new Label(); title.AutoSize = true; title.Text = "BUFFY VOICE"; title.ForeColor = Color.FromArgb(255, 70, 85);
            title.Font = new Font("Segoe UI", 12f, FontStyle.Bold); title.Location = new Point(14, 8);
            status = new Label(); status.AutoEllipsis = true; status.Text = "starting..."; status.ForeColor = Color.FromArgb(160, 225, 255);
            status.Location = new Point(14, 36); status.Size = new Size(Width - 36, 20);
            logBox = new TextBox(); logBox.Multiline = true; logBox.ReadOnly = true; logBox.ScrollBars = ScrollBars.Vertical;
            logBox.BackColor = Color.FromArgb(18, 18, 22); logBox.ForeColor = Color.FromArgb(230, 234, 242); logBox.BorderStyle = BorderStyle.FixedSingle;
            logBox.Location = new Point(14, 62); logBox.Size = new Size(Width - 36, 270);
            logBox.Font = new Font("Segoe UI", 9.5f);

            Label micLbl = new Label(); micLbl.AutoSize = true; micLbl.Text = "Mic:"; micLbl.ForeColor = Color.FromArgb(130, 136, 150); micLbl.Location = new Point(14, 346);
            micBox = new ComboBox(); micBox.DropDownStyle = ComboBoxStyle.DropDownList; micBox.Location = new Point(52, 342); micBox.Size = new Size(340, 24);
            micBox.BackColor = Color.FromArgb(24, 24, 30); micBox.ForeColor = Color.FromArgb(230, 234, 242); micBox.FlatStyle = FlatStyle.Flat;
            micBox.Items.Add("Default mic"); foreach (string d in Recorder.Devices()) micBox.Items.Add(d);
            int sel; if (int.TryParse(Settings.Mic, out sel) && sel + 1 >= 0 && sel + 1 < micBox.Items.Count) micBox.SelectedIndex = sel + 1; else micBox.SelectedIndex = 0;
            micBox.SelectedIndexChanged += delegate { Settings.Mic = (micBox.SelectedIndex - 1).ToString(); Settings.Save(); };

            talkBtn = new Button(); talkBtn.Text = "TALK (F9)"; talkBtn.Location = new Point(Width - 130, 340); talkBtn.Size = new Size(100, 28);
            talkBtn.FlatStyle = FlatStyle.Flat; talkBtn.FlatAppearance.BorderColor = Color.FromArgb(255, 70, 85); talkBtn.BackColor = Color.FromArgb(32, 14, 18); talkBtn.ForeColor = Color.White;
            talkBtn.Click += delegate { StartTalk(); talkBtn.Enabled = false; };

            hint = new Label(); hint.AutoSize = true;
            hint.Text = "F9 = talk    F10 = continuous listening    say 'exit Buffy' to close";
            hint.ForeColor = Color.FromArgb(130, 136, 150); hint.Font = new Font("Segoe UI", 8.5f); hint.Location = new Point(14, 376);

            Controls.AddRange(new Control[] { title, status, logBox, micLbl, micBox, talkBtn, hint });
            FormClosing += delegate
            {
                continuous = false;
                try { if (rec != null) { rec.Dispose(); rec = null; } } catch { }
                try { Native.UnregisterHotKey(Handle, HOT_TALK); Native.UnregisterHotKey(Handle, HOT_CONT); } catch { }
            };

            speech = new Speech();
            Actions.speech = speech;
            Actions.log = delegate(string s) { if (s == "__EXIT__") BeginInvoke((Action)Close); };

            cursor = new BigCursor(); cursor.Show();
            follow = new System.Windows.Forms.Timer(); follow.Interval = 15; follow.Tick += delegate { cursor.Follow(); }; follow.Start();

            Shown += delegate { StartEngine(); };
        }

        void Log(string who, string text)
        {
            if (IsDisposed) return;
            if (InvokeRequired) { try { BeginInvoke((Action)delegate { Log(who, text); }); } catch { } return; }
            logBox.AppendText(who + ": " + text + "\r\n");
        }
        void SetStatus(string s)
        {
            if (IsDisposed) return;
            if (InvokeRequired) { try { BeginInvoke((Action)delegate { SetStatus(s); }); } catch { } return; }
            status.Text = s;
        }
        void StartTalk()
        {
            if (busy || continuous) { talkBtn.Enabled = true; return; }
            try { Console.Beep(900, 70); } catch { }
            busy = true; SetStatus("listening...");
            runningTask = 0;
            ThreadPool.QueueUserWorkItem(delegate
            {
                try { ListenAndAct(); }
                catch (Exception ex) { SetStatus("error: " + ex.Message); }
                busy = false;
                try { BeginInvoke((Action)delegate { talkBtn.Enabled = true; }); } catch { }
            });
        }
        void StartEngine()
        {
            try
            {
                if (!Brain.HasKey)
                {
                    try
                    {
                        rec = new System.Speech.Recognition.SpeechRecognitionEngine();
                        rec.LoadGrammar(new System.Speech.Recognition.DictationGrammar());
                    }
                    catch { rec = null; }
                }
                bool ok1 = Native.RegisterHotKey(Handle, HOT_TALK, 0x4000, 0x78); // F9
                bool ok2 = Native.RegisterHotKey(Handle, HOT_CONT, 0x4000, 0x79); // F10
                if (!ok1 || !ok2) { SetStatus("hotkeys busy (another Buffy open?)"); return; }
                if (Brain.HasKey) SetStatus("ready. Press F9 and talk. AI brain: ON (" + Settings.Model + ")");
                else SetStatus("ready. Press F9 and talk. No AI key yet - add apikey= to settings.txt");
            }
            catch (Exception ex) { SetStatus("start error: " + ex.Message); }
        }

        // Records one phrase, works out the words, runs it. Returns when done.
        void ListenAndAct()
        {
            int mic = -1; int.TryParse(Settings.Mic, out mic);
            bool heard; string err;
            byte[] pcm = Recorder.Record(mic, 9000, true, out heard, out err);
            if (err != null) { SetStatus("mic error: " + err); return; }
            if (!heard || pcm.Length < 3200) { SetStatus("didn't hear you. Check the Mic box or talk louder."); return; }
            SetStatus("thinking...");
            string text = null;
            if (Brain.HasKey)
            {
                text = Brain.Transcribe(Recorder.ToWav(pcm));
                if (text != null && text.StartsWith("__ERR__")) { SetStatus("Whisper error: " + text.Substring(7)); text = null; }
            }
            if (text == null && rec != null)
            {
                try
                {
                    SpeechAudioFormatInfo fmt = new SpeechAudioFormatInfo(Recorder.RATE, AudioBitsPerSample.Sixteen, AudioChannel.Mono);
                    MemoryStream ms = new MemoryStream(pcm);
                    rec.SetInputToAudioStream(ms, fmt);
                    System.Speech.Recognition.RecognitionResult r = rec.Recognize(new TimeSpan(0, 0, 8));
                    text = r != null ? r.Text : "";
                }
                catch (Exception ex) { SetStatus("speech error: " + ex.Message); }
            }
            if (text == null) return;
            if (text.Trim().Length == 0) { SetStatus("heard you, but got no words. Try again."); return; }
            Log("you", text);
            Process(text);
        }

        void Process(string text)
        {
            // local commands first
            string res = Actions.Run(text);
            if (res == "__EXIT__" || res == "bye") return;
            if (!res.StartsWith("unknown:"))
            {
                if (res.Length > 0) SetStatus(res);
                return;
            }
            // not a command -> AI brain
            string question = text;
            if (question.ToLowerInvariant().StartsWith("ask buffy ")) question = question.Substring(10);
            if (Brain.HasKey)
            {
                SetStatus("asking Buffy...");
                string answer = Brain.Ask(question);
                if (answer.StartsWith("__ERR__")) { SetStatus("AI error: " + answer.Substring(7)); return; }
                Log("buffy", answer);
                speech.Speak(answer);
                SetStatus("ready");
            }
            else
            {
                Log("buffy", "(no AI key set - only commands work)");
                SetStatus("I can't answer questions without an API key.");
            }
        }

        void ToggleContinuous()
        {
            continuous = !continuous;
            if (continuous)
            {
                SetStatus("continuous listening ON. Say 'sleep' or press F10 to stop.");
                ThreadPool.QueueUserWorkItem(delegate
                {
                    while (continuous)
                    {
                        if (busy) { Thread.Sleep(100); continue; }
                        busy = true;
                        try { ListenAndAct(); } catch (Exception ex) { SetStatus("error: " + ex.Message); }
                        busy = false;
                        speech.WaitIdle();
                        Thread.Sleep(150);
                    }
                });
            }
            else { SetStatus("continuous listening off."); }
        }

        protected override void WndProc(ref Message m)
        {
            if (m.Msg == 0x312) // WM_HOTKEY
            {
                int id = m.WParam.ToInt32();
                if (id == HOT_TALK) StartTalk();
                else if (id == HOT_CONT) ToggleContinuous();
            }
            base.WndProc(ref m);
        }
    }

    static class Program
    {
        [STAThread]
        static int Main(string[] args)
        {
            Brain.Init();
            Settings.Load();
            // Test mode: Buffy.exe --cmd "text" --out file.txt   |   --cmd --mictest --out file.txt   |   --cmd --ask "hi" --out file.txt
            for (int i = 0; i + 1 < args.Length; i++)
            {
                if (args[i] == "--cmd")
                {
                    string text = args[i + 1], outFile = null;
                    for (int j = 0; j + 1 < args.Length; j++) if (args[j] == "--out") outFile = args[j + 1];
                    string res = "";
                    try
                    {
                        if (text == "--mictest")
                        {
                            List<string> devs = Recorder.Devices();
                            bool heard; string err;
                            byte[] pcm = Recorder.Record(-1, 2500, false, out heard, out err);
                            res = "devs=" + devs.Count + " [" + string.Join(" | ", devs.ToArray()) + "] default_bytes=" + pcm.Length + " voice=" + heard + " err=" + (err ?? "none");
                        }
                        else if (text == "--ask")
                        {
                            string q = args[i + 2];
                            res = Brain.HasKey ? Brain.Ask(q) : "no api key";
                        }
                        else res = Actions.Run(text);
                    }
                    catch (Exception ex) { res = "ERROR: " + ex.Message; }
                    if (outFile != null) File.WriteAllText(outFile, res);
                    return 0;
                }
            }
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.Run(new BuffyForm());
            return 0;
        }
    }
}
