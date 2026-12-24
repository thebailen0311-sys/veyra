using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Net;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using System.Web.Script.Serialization;

/// One Minecraft setup: its own version, mods, packs, settings and worlds.
class Instance {
	public string Id, Name, Game;
	public bool Glasune, Vulkan;
	/// Leaves out everything that acts for you: the Legit edition of the client.
	public bool Legit;
	/// Sodium and friends: wanted until they are in once, so what you remove stays removed.
	public bool Boost;
	/// Megabytes the game may use.
	public int Memory = Hardware.Memory();
	public List<Mod> Mods = new List<Mod>();

	public string Folder { get { return Path.Combine(Store.Root, "instances", Id); } }
	public string ModFolder { get { return Path.Combine(Folder, "mods"); } }

	public void Save() {
		Directory.CreateDirectory(Folder);
		Store.Write(Path.Combine(Folder, "instance.json"), Json.Write(new Dictionary<string, object> {
			{ "name", Name }, { "game", Game }, { "client", Glasune }, { "legit", Legit }, { "vulkan", Vulkan }, { "boost", Boost }, { "memory", Memory },
			{ "mods", Mods.Select(m => new Dictionary<string, object> { { "file", m.File }, { "title", m.Title }, { "project", m.Project }, { "icon", m.Icon }, { "kind", m.Kind }, { "on", m.On } }).ToList() }
		}));
	}
}

static class Hardware {
	static int total;

	/// Installed memory in megabytes.
	public static int Total() {
		if (total == 0) {
			try { total = (int) (new Microsoft.VisualBasic.Devices.ComputerInfo().TotalPhysicalMemory / 1048576); } catch (Exception) { total = 8192; }
		}
		return total;
	}

	/// More than the game needs only makes its pauses longer.
	public static int Memory() {
		return Total() >= 15000 ? 4096 : Total() >= 7000 ? 3072 : 2048;
	}
}

/// Looks for a newer launcher on GitHub and swaps it in after checking its SHA-256.
/// What a version brought: from the list built into the launcher, and the newer one online.
class News {
	public string Version = "", Title = "", Summary = "", Date = "";
	public List<string> Changes = new List<string>();
	static List<News> all;

	static string Kept { get { return Path.Combine(Store.Root, "changelog.json"); } }
	static string Read { get { return Path.Combine(Store.Root, "news-seen"); } }

	static List<News> Parse(string json) {
		var list = new List<News>();
		foreach (var d in Json.Map(json).Maps("entries")) {
			var n = new News { Version = d.Text("version"), Title = d.Text("title"), Summary = d.Text("summary"), Date = d.Text("date") };
			foreach (object c in d.Items("changes")) n.Changes.Add(Convert.ToString(c));
			System.Version v;
			if (System.Version.TryParse(n.Version, out v)) list.Add(n);
		}
		return list;
	}

	public static List<News> All {
		get {
			if (all != null) return all;
			var found = new Dictionary<string, News>();
			try {
				using (Stream s = Store.Resource("changelog.json")) if (s != null) using (var r = new StreamReader(s, Encoding.UTF8)) foreach (News n in Parse(r.ReadToEnd())) found[n.Version] = n;
			} catch (Exception) { }
			try {
				if (System.IO.File.Exists(Kept)) foreach (News n in Parse(System.IO.File.ReadAllText(Kept))) if (!found.ContainsKey(n.Version)) found[n.Version] = n;
			} catch (Exception) { }
			return all = found.Values.OrderByDescending(n => System.Version.Parse(n.Version)).ToList();
		}
	}

	public static void Refresh() {
		string repo = Update.Repo();
		if (!Regex.IsMatch(repo, "^[A-Za-z0-9-]+/[A-Za-z0-9._-]+$")) return;
		string json = Web.Get("https://raw.githubusercontent.com/" + repo + "/main/changelog.json");
		if (Parse(json).Count == 0) return;
		Store.Write(Kept, json);
		all = null;
	}

	public static News Of(string version) {
		return All.FirstOrDefault(n => n.Version == version);
	}

	/// From the text of a release, for a version the list does not know yet.
	public static News From(string version, string notes) {
		var n = new News { Version = version };
		foreach (string line in (notes ?? "").Split('\n')) {
			string s = Regex.Replace(line.Trim(), "^[-*#]+\\s*", "").Replace("**", "").Replace("`", "").Trim();
			if (s != "" && Regex.IsMatch(line.Trim(), "^[-*] ")) n.Changes.Add(s);
		}
		return n;
	}

	public string When {
		get {
			DateTime d;
			return DateTime.TryParse(Date, System.Globalization.CultureInfo.InvariantCulture, System.Globalization.DateTimeStyles.None, out d) ? d.ToString("MMM d", System.Globalization.CultureInfo.InvariantCulture) : "";
		}
	}

	/// This version has not been read about on this computer.
	public static bool Unread {
		get {
			try { return Of(Update.Version) != null && (!System.IO.File.Exists(Read) || System.IO.File.ReadAllText(Read).Trim() != Update.Version); } catch (Exception) { return false; }
		}
	}

	public static void Mark() {
		try {
			Directory.CreateDirectory(Store.Root);
			System.IO.File.WriteAllText(Read, Update.Version);
		} catch (Exception) { }
	}
}

static class Update {
	public const string Version = "1.6.0";
	public static string Tag = "", File = "", Sums = "", Notes = "";

	/// "owner/name", from a file built into the launcher. Empty: no updates.
	public static string Repo() {
		using (Stream s = Store.Resource("repo.txt")) {
			if (s == null) return "";
			using (var r = new StreamReader(s)) return r.ReadToEnd().Trim();
		}
	}

	static bool Newer(string tag) {
		System.Version a, b;
		return System.Version.TryParse(tag.TrimStart('v'), out a) && System.Version.TryParse(Version, out b) && a > b;
	}

	public static bool Look() {
		string repo = Repo();
		if (!Regex.IsMatch(repo, "^[A-Za-z0-9-]+/[A-Za-z0-9._-]+$")) return false;
		var d = Json.Map(Web.Get("https://api.github.com/repos/" + repo + "/releases/latest"));
		if (!Newer(d.Text("tag_name"))) return false;
		string from = "https://github.com/" + repo + "/releases/download/", exe = "", sums = "";
		foreach (var a in d.Maps("assets")) {
			string url = a.Text("browser_download_url");
			if (!url.StartsWith(from, StringComparison.OrdinalIgnoreCase)) continue;
			if (a.Text("name") == "GlasuneLauncher.exe") exe = url;
			if (a.Text("name") == "SHA256SUMS.txt") sums = url;
		}
		if (exe == "" || sums == "") return false;
		File = exe;
		Sums = sums;
		Tag = d.Text("tag_name").TrimStart('v');
		Notes = d.Text("body");
		return true;
	}

	/// The hash a line of SHA256SUMS.txt gives for this file, or nothing.
	public static string Expected(string sums, string name) {
		foreach (string line in sums.Split('\n')) {
			var m = Regex.Match(line.Trim(), "^([0-9a-fA-F]{64})\\s+\\*?(.+)$");
			if (m.Success && m.Groups[2].Value.Trim() == name) return m.Groups[1].Value.ToLowerInvariant();
		}
		return "";
	}

	public static string Hash(string file) {
		using (var sha = SHA256.Create()) using (Stream s = System.IO.File.OpenRead(file)) return BitConverter.ToString(sha.ComputeHash(s)).Replace("-", "").ToLowerInvariant();
	}

	/// Returns the launcher to start next.
	public static string Get(Action<long, long> tell = null) {
		string own = Assembly.GetExecutingAssembly().Location, fresh = own + ".new", old = own + ".old";
		string want = Expected(Web.Get(Sums), "GlasuneLauncher.exe");
		if (want == "") throw new Exception("The release has no checksum for the launcher.");
		Web.File(File, fresh, "", tell);
		if (Hash(fresh) != want) {
			System.IO.File.Delete(fresh);
			throw new Exception("The download does not match its checksum. Nothing was changed.");
		}
		// Windows lets a running program be moved, but not overwritten.
		if (System.IO.File.Exists(old)) System.IO.File.Delete(old);
		System.IO.File.Move(own, old);
		try {
			System.IO.File.Move(fresh, own);
		} catch (Exception) {
			System.IO.File.Move(old, own);
			throw;
		}
		return own;
	}

	public static void Tidy() {
		try { System.IO.File.Delete(Assembly.GetExecutingAssembly().Location + ".old"); } catch (Exception) { }
	}
}

class Mod {
	public string File, Title, Project, Icon, Kind = "mod";
	public bool On = true;
}

class Hit {
	public string Project, Title, About, Author, Icon, Type;
	public long Downloads;
}

static class Kinds {
	public const string Mod = "mod", Pack = "resourcepack", Shader = "shader";

	public static string Folder(Instance i, string kind) {
		if (kind == Shader) return Path.Combine(i.Folder, "shaderpacks");
		if (kind == Pack) return Path.Combine(i.Folder, "resourcepacks");
		return i.ModFolder;
	}

	public static string Place(Instance i, Mod m) {
		return Path.Combine(Folder(i, m.Kind), m.File + (m.On ? "" : ".disabled"));
	}

	public static string Label(string kind) {
		return kind == Shader ? "shader" : kind == Pack ? "texture pack" : "mod";
	}
}

static class Json {
	static readonly JavaScriptSerializer Js = new JavaScriptSerializer { MaxJsonLength = int.MaxValue, RecursionLimit = 200 };

	public static string Write(object o) {
		return Js.Serialize(o);
	}

	public static Dictionary<string, object> Map(string s) {
		return Js.Deserialize<Dictionary<string, object>>(s);
	}

	public static object[] List(string s) {
		return Js.Deserialize<object[]>(s);
	}

	public static string Text(this Dictionary<string, object> d, string key) {
		if (d == null) return "";
		object o;
		return d.TryGetValue(key, out o) && o != null ? o.ToString() : "";
	}

	/// Reads any true/false value, whether it came back as a bool or as text.
	public static bool Flag(this Dictionary<string, object> d, string key) {
		if (d == null) return false;
		object o;
		if (!d.TryGetValue(key, out o) || o == null) return false;
		if (o is bool) return (bool) o;
		return string.Equals(o.ToString(), "True", StringComparison.OrdinalIgnoreCase) || o.ToString() == "true" || o.ToString() == "1";
	}

	public static IEnumerable<Dictionary<string, object>> Maps(this Dictionary<string, object> d, string key) {
		object o;
		if (d == null || !d.TryGetValue(key, out o) || !(o is System.Collections.IEnumerable) || o is string) yield break;
		foreach (object x in (System.Collections.IEnumerable) o) if (x is Dictionary<string, object>) yield return (Dictionary<string, object>) x;
	}

	public static IEnumerable<object> Items(this Dictionary<string, object> d, string key) {
		object o;
		if (d == null || !d.TryGetValue(key, out o) || o == null) return new object[0];
		if (o is object[]) return (object[]) o;
		if (o is System.Collections.IEnumerable && !(o is string)) return ((System.Collections.IEnumerable) o).Cast<object>();
		return new object[0];
	}
}

static class Web {
	public class Reply {
		public int Code;
		public string Body = "";
		public bool Ok { get { return Code >= 200 && Code < 300; } }
	}

	static WebClient Client() {
		ServicePointManager.SecurityProtocol = SecurityProtocolType.Tls12;
		var w = new WebClient { Encoding = Encoding.UTF8 };
		w.Headers[HttpRequestHeader.UserAgent] = "glasune-launcher/" + Update.Version;
		return w;
	}

	public static string Get(string url) {
		try {
			using (var w = Client()) return w.DownloadString(url);
		} catch (WebException e) {
			throw new Exception("Could not reach " + new Uri(url).Host + ". Check your connection. (" + e.Message + ")");
		}
	}

	/// Full control request: returns the body even for 4xx, which sign-in needs to read.
	public static Reply Send(string url, string method, string body, string contentType, string bearer = null) {
		try {
			ServicePointManager.SecurityProtocol = SecurityProtocolType.Tls12;
			var req = (HttpWebRequest) WebRequest.Create(url);
			req.Method = method;
			req.Timeout = 30000;
			req.ReadWriteTimeout = 30000;
			req.UserAgent = "glasune-launcher/" + Update.Version;
			req.Accept = "application/json";
			if (bearer != null) req.Headers[HttpRequestHeader.Authorization] = "Bearer " + bearer;
			if (body != null) {
				req.ContentType = contentType ?? "application/json";
				byte[] data = Encoding.UTF8.GetBytes(body);
				req.ContentLength = data.Length;
				using (Stream s = req.GetRequestStream()) s.Write(data, 0, data.Length);
			}
			using (var resp = (HttpWebResponse) req.GetResponse())
			using (var r = new StreamReader(resp.GetResponseStream(), Encoding.UTF8))
				return new Reply { Code = (int) resp.StatusCode, Body = r.ReadToEnd() };
		} catch (WebException e) {
			var resp = e.Response as HttpWebResponse;
			if (resp != null) {
				using (resp) using (var r = new StreamReader(resp.GetResponseStream(), Encoding.UTF8))
					return new Reply { Code = (int) resp.StatusCode, Body = r.ReadToEnd() };
			}
			throw new Exception("Could not reach " + new Uri(url).Host + ". Check your connection. (" + e.Message + ")");
		}
	}

	/// Downloads next to the target and checks it, so a broken file never ends up in a mods folder.
	/// Tells how many bytes are here and how many there will be, if somebody wants to know.
	public static void File(string url, string to, string sha1, Action<long, long> tell = null) {
		string tmp = to + ".part";
		try {
			using (var w = Client()) {
				if (tell == null) w.DownloadFile(url, tmp);
				else using (Stream from = w.OpenRead(url)) using (Stream disk = System.IO.File.Create(tmp)) {
					long all, got = 0;
					long.TryParse(w.ResponseHeaders["Content-Length"], out all);
					var piece = new byte[65536];
					for (int n; (n = from.Read(piece, 0, piece.Length)) > 0; ) {
						disk.Write(piece, 0, n);
						tell(got += n, all);
					}
					if (all > 0 && got != all) throw new Exception("the connection broke off");
				}
			}
			if (!string.IsNullOrEmpty(sha1)) {
				using (var s = System.IO.File.OpenRead(tmp)) using (var h = SHA1.Create()) {
					string got = BitConverter.ToString(h.ComputeHash(s)).Replace("-", "").ToLowerInvariant();
					if (got != sha1.ToLowerInvariant()) throw new Exception("the file arrived damaged");
				}
			}
			if (System.IO.File.Exists(to)) System.IO.File.Delete(to);
			System.IO.File.Move(tmp, to);
		} catch (Exception e) {
			if (System.IO.File.Exists(tmp)) System.IO.File.Delete(tmp);
			throw new Exception("Download from " + new Uri(url).Host + " failed: " + e.Message);
		}
	}
}

static class Store {
	public static string Root = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "GlasuneLauncher");
	/// Accounts stay on this computer; the roaming folder can be copied to others.
	public static string Local = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "GlasuneLauncher");
	public static string Minecraft = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".minecraft");
	/// Game versions Glasune itself is built for.
	public static readonly string[] Builds = { "26.3", "26.2", "26.1.2", "1.21.11" };

	/// Brings along what the launcher kept under its old name. Folders are only renamed, so it is all or nothing;
	/// while something in the old one is still open it is used where it lies, and moved another time.
	public static void Adopt() {
		Root = Adopt(Path.Combine(Path.GetDirectoryName(Root), "VeyraLauncher"), Root);
		Local = Adopt(Path.Combine(Path.GetDirectoryName(Local), "VeyraLauncher"), Local);
	}

	public static string Adopt(string old, string now) {
		if (Directory.Exists(now) || !Directory.Exists(old)) return now;
		try {
			Directory.Move(old, now);
			return now;
		} catch (IOException) {
			return old;
		} catch (UnauthorizedAccessException) {
			return old;
		}
	}

	public static void Write(string file, string text) {
		string tmp = file + ".tmp";
		File.WriteAllText(tmp, text, new UTF8Encoding(false));
		if (File.Exists(file)) File.Replace(tmp, file, null);
		else File.Move(tmp, file);
	}

	public static List<Instance> All() {
		var list = new List<Instance>();
		string dir = Path.Combine(Root, "instances");
		if (!Directory.Exists(dir)) return list;
		foreach (string f in Directory.GetDirectories(dir).OrderBy(Directory.GetCreationTimeUtc)) {
			string file = Path.Combine(f, "instance.json");
			if (!File.Exists(file)) continue;
			try {
				var d = Json.Map(File.ReadAllText(file));
				var i = new Instance { Id = Path.GetFileName(f), Name = d.Text("name"), Game = d.Text("game"), Glasune = d.Flag("client") || d.Flag("veyra"), Legit = d.Flag("legit"), Vulkan = d.Flag("vulkan"), Boost = d.Flag("boost") };
				int mb;
				if (int.TryParse(d.Text("memory"), out mb) && mb >= 1024) i.Memory = Math.Min(mb, Math.Max(2048, Hardware.Total()));
				foreach (var m in d.Maps("mods")) {
					string kind = m.Text("kind"); if (kind == "") kind = Kinds.Mod;
					i.Mods.Add(new Mod { File = m.Text("file"), Title = m.Text("title"), Project = m.Text("project"), Icon = m.Text("icon"), Kind = kind, On = m.Flag("on") });
				}
				// Files dropped into a folder by hand show up too, deleted ones disappear.
				i.Mods.RemoveAll(m => !File.Exists(Kinds.Place(i, m)));
				foreach (string kind in new[] { Kinds.Mod, Kinds.Pack, Kinds.Shader }) {
					string folder = Kinds.Folder(i, kind);
					if (!Directory.Exists(folder)) continue;
					foreach (string path in Directory.GetFiles(folder)) {
						string name = Path.GetFileName(path), bare = name.EndsWith(".disabled") ? name.Substring(0, name.Length - 9) : name;
						bool fits = kind == Kinds.Mod ? bare.EndsWith(".jar") : bare.EndsWith(".zip") || bare.EndsWith(".mcpack");
						if (!fits) continue;
						if (kind == Kinds.Mod && (bare.StartsWith("glasune-client-") || bare.StartsWith("veyra-client-"))) continue;
						if (i.Mods.All(m => m.File != bare || m.Kind != kind)) i.Mods.Add(new Mod { File = bare, Title = Path.GetFileNameWithoutExtension(bare), Project = "", Icon = "", Kind = kind, On = name == bare });
					}
				}
				list.Add(i);
			} catch (Exception) {
				// A damaged file hides that one instance; its folder stays.
			}
		}
		return list;
	}

	public static Instance Create(string name, string game, bool legit = false, bool boost = false) {
		string id = new string(name.ToLowerInvariant().Select(c => char.IsLetterOrDigit(c) && c < 128 ? c : '-').ToArray()).Trim('-');
		if (id.Length == 0) id = "instance";
		string free = id;
		for (int n = 2; Directory.Exists(Path.Combine(Root, "instances", free)); n++) free = id + "-" + n;
		var i = new Instance { Id = free, Name = name, Game = game, Glasune = Builds.Contains(game), Legit = legit, Boost = boost };
		Directory.CreateDirectory(i.ModFolder);
		foreach (string f in new[] { "options.txt", "servers.dat" }) {
			string from = Path.Combine(Minecraft, f);
			if (File.Exists(from)) File.Copy(from, Path.Combine(i.Folder, f));
		}
		i.Save();
		return i;
	}

	/// Into the recycle bin, worlds and all, so a wrong click can be undone.
	public static void Delete(Instance i) {
		Microsoft.VisualBasic.FileIO.FileSystem.DeleteDirectory(i.Folder, Microsoft.VisualBasic.FileIO.UIOption.OnlyErrorDialogs, Microsoft.VisualBasic.FileIO.RecycleOption.SendToRecycleBin);
	}

	public static void Toggle(Instance i, Mod m) {
		string from = Kinds.Place(i, m);
		m.On = !m.On;
		File.Move(from, Kinds.Place(i, m));
		i.Save();
	}

	public static void Remove(Instance i, Mod m) {
		File.Delete(Kinds.Place(i, m));
		i.Mods.Remove(m);
		i.Save();
	}

	public static List<string> Games() {
		var list = new List<string>();
		foreach (object o in Json.List(Web.Get("https://meta.fabricmc.net/v2/versions/game"))) {
			var d = (Dictionary<string, object>) o;
			if (d.Flag("stable")) list.Add(d.Text("version"));
		}
		return list;
	}

	/// Everything the game needs to start with this instance. Returns the name of its Fabric version.
	public static string Prepare(Instance i, Action<string, double> tell) {
		tell("Checking Fabric", 0.1);
		string loader = "";
		string local = LocalProfile(i.Game, out loader);
		string id = local, dir, json;
		if (id == "") {
			foreach (object o in Json.List(Web.Get("https://meta.fabricmc.net/v2/versions/loader/" + i.Game))) {
				loader = ((Dictionary<string, object>) ((Dictionary<string, object>) o)["loader"]).Text("version");
				break;
			}
			if (loader == "") throw new Exception("Fabric does not support Minecraft " + i.Game + " yet.");
			id = "fabric-loader-" + loader + "-" + i.Game;
			dir = Path.Combine(Minecraft, "versions", id);
			json = Path.Combine(dir, id + ".json");
			if (!File.Exists(json)) {
				Directory.CreateDirectory(dir);
				Write(json, Web.Get("https://meta.fabricmc.net/v2/versions/loader/" + i.Game + "/" + loader + "/profile/json"));
			}
		}
		tell("Checking Fabric API", 0.4);
		Directory.CreateDirectory(i.ModFolder);
		if (i.Mods.All(m => m.Project != Modrinth.FabricApi)) {
			try {
				Modrinth.Install(i, Modrinth.FabricApi, "Fabric API", "", new HashSet<string>());
			} catch (Exception) {
				// No network: an existing Fabric API jar or the old list entry can still run the game.
				bool have = i.Mods.Any(m => m.Project == Modrinth.FabricApi) || Directory.GetFiles(i.ModFolder, "fabric-api-*.jar").Length > 0;
				if (!have) throw new Exception("Fabric API is not installed and Modrinth could not be reached.");
				if (i.Mods.All(m => m.Project != Modrinth.FabricApi)) {
					string jar = Directory.GetFiles(i.ModFolder, "fabric-api-*.jar").First();
					i.Mods.Add(new Mod { File = Path.GetFileName(jar), Title = "Fabric API", Project = Modrinth.FabricApi, Kind = Kinds.Mod, On = true });
					i.Save();
				}
			}
		}
		if (i.Boost) {
			tell("Adding speed mods", 0.6);
			if (Modrinth.Boost(i)) {
				i.Boost = false;
				i.Save();
			}
		}
		tell("Checking Glasune", 0.75);
		// Up to 1.5.9 the client was called Veyra; two of it would not start.
		foreach (string old in Directory.GetFiles(i.ModFolder, "glasune-client-*.jar").Concat(Directory.GetFiles(i.ModFolder, "veyra-client-*.jar"))) File.Delete(old);
		if (i.Glasune && Builds.Contains(i.Game)) {
			using (Stream from = Resource("glasune-" + i.Game + ".jar")) using (Stream to = File.Create(Path.Combine(i.ModFolder, "glasune-client-" + i.Game + ".jar"))) from.CopyTo(to);
		}
		tell("Ready", 1);
		return id;
	}

	static string LocalProfile(string game, out string loader) {
		loader = "";
		string versions = Path.Combine(Minecraft, "versions");
		if (!Directory.Exists(versions)) return "";
		string best = null; string bestLoader = "";
		foreach (string dir in Directory.GetDirectories(versions)) {
			string name = Path.GetFileName(dir);
			if (!name.StartsWith("fabric-loader-") || !name.EndsWith("-" + game)) continue;
			string file = Path.Combine(dir, name + ".json");
			if (!File.Exists(file)) continue;
			try {
				var d = Json.Map(File.ReadAllText(file));
				if (d.Text("inheritsFrom") != game) continue;
				if (best == null || string.CompareOrdinal(name, best) > 0) { best = name; bestLoader = name.Substring("fabric-loader-".Length, name.Length - "fabric-loader-".Length - game.Length - 1); }
			} catch (Exception) { }
		}
		loader = bestLoader;
		return best ?? "";
	}

	public static Stream Resource(string name) {
		return Assembly.GetExecutingAssembly().GetManifestResourceStream(name);
	}
}

class Account {
	public string Id, Kind, Name, Uuid, Access, Refresh;
	public long Expires;
	public bool Offline { get { return Kind == "offline"; } }
}

/// Local account list. Offline accounts need no server; Microsoft ones hold a token that is renewed when needed.
static class Accounts {
	public static List<Account> All = new List<Account>();
	public static Account Current;
	static string FilePath { get { return Path.Combine(Store.Local, "accounts.json"); } }
	static string Before { get { return Path.Combine(Store.Root, "accounts.json"); } }

	public static long Now() { return (long) (DateTime.UtcNow - new DateTime(1970, 1, 1, 0, 0, 0, DateTimeKind.Utc)).TotalSeconds; }

	/// Has to run at every start, before anything can be saved: saving writes the whole list.
	public static void Load() {
		All.Clear(); Current = null;
		if (!Read(FilePath)) Read(FilePath + ".bak");
		// Up to 1.4 they were kept next to the instances. Whatever is still there is taken over once.
		if (!File.Exists(Before)) return;
		var chosen = Current;
		if (!Read(Before)) return;
		if (chosen != null) Current = chosen;
		if (!Save()) return;
		try {
			File.Delete(Before);
		} catch (Exception) {
			// It is read again next time and changes nothing.
		}
	}

	/// Adds the accounts of one file to the list. False when there is no file or it is damaged.
	static bool Read(string file) {
		try {
			if (!File.Exists(file)) return false;
			var d = Json.Map(File.ReadAllText(file));
			foreach (var m in d.Maps("accounts")) {
				long exp = 0; long.TryParse(m.Text("expires"), out exp);
				if (All.Any(a => a.Id == m.Text("id"))) continue;
				All.Add(new Account { Id = m.Text("id"), Kind = m.Text("kind"), Name = m.Text("name"), Uuid = m.Text("uuid"), Access = m.Text("access"), Refresh = m.Text("refresh"), Expires = exp });
			}
			string cur = d.Text("current");
			Current = All.FirstOrDefault(a => a.Id == cur) ?? All.FirstOrDefault();
			return true;
		} catch (Exception) {
			return false;
		}
	}

	/// False when the disk did not take it.
	public static bool Save() {
		try {
			Directory.CreateDirectory(Store.Local);
			// The last good list stays next to the new one.
			if (File.Exists(FilePath)) File.Copy(FilePath, FilePath + ".bak", true);
			Store.Write(FilePath, Json.Write(new Dictionary<string, object> {
				{ "current", Current != null ? Current.Id : "" },
				{ "accounts", All.Select(a => new Dictionary<string, object> { { "id", a.Id }, { "kind", a.Kind }, { "name", a.Name }, { "uuid", a.Uuid }, { "access", a.Access }, { "refresh", a.Refresh }, { "expires", a.Expires } }).ToList() }
			}));
			return true;
		} catch (Exception) {
			return false;
		}
	}

	public static Account AddOffline(string raw) {
		string name = (raw ?? "").Trim();
		if (name.Length < 1 || name.Length > 16) throw new Exception("An offline name must have 1 to 16 characters.");
		if (!Regex.IsMatch(name, "^[A-Za-z0-9_]+$")) throw new Exception("Use only letters, numbers and _ in an offline name.");
		var have = All.FirstOrDefault(a => a.Offline && string.Equals(a.Name, name, StringComparison.OrdinalIgnoreCase));
		if (have != null) { Current = have; Save(); return have; }
		string uuid = OfflineUuid(name);
		var acc = new Account { Id = "off-" + uuid, Kind = "offline", Name = name, Uuid = uuid, Access = "0", Expires = long.MaxValue };
		All.Add(acc); Current = acc; Save();
		return acc;
	}

	public static void AddMicrosoft(Account acc) {
		var old = All.FirstOrDefault(a => a.Kind == "microsoft" && a.Uuid == acc.Uuid);
		if (old != null) {
			old.Name = acc.Name; old.Access = acc.Access; old.Refresh = acc.Refresh; old.Expires = acc.Expires;
			Current = old;
		} else {
			All.Add(acc); Current = acc;
		}
		Save();
	}

	public static string OfflineUuid(string name) {
		using (var md5 = MD5.Create()) {
			byte[] h = md5.ComputeHash(Encoding.UTF8.GetBytes("OfflinePlayer:" + name));
			h[6] = (byte) ((h[6] & 0x0f) | 0x30);
			h[8] = (byte) ((h[8] & 0x3f) | 0x80);
			return new Guid(h).ToString();
		}
	}

	public static void Select(Account a) { Current = a; Save(); }

	public static void Remove(Account a) {
		All.Remove(a);
		if (Current == a) Current = All.FirstOrDefault();
		Save();
	}

	public static void EnsureUsable() {
		if (Current == null) throw new Exception("Add an account first.");
		if (Current.Kind == "microsoft" && Current.Expires < Now() + 120) Auth.Refresh(Current);
	}
}

/// Small saved choices, such as sound.
static class Prefs {
	public static bool Sound = true, Ambience = true, Calm = false;
	/// 0 to 100, for the clicks and the music alike.
	public static int Volume = 100, Best = 0;
	public static string Theme = "";
	static bool? festive;
	/// Snow, lights and carols: by the calendar until somebody chooses.
	public static bool Festive {
		get { return festive ?? global::Festive.Season; }
		set { festive = value; }
	}
	static string FilePath { get { return Path.Combine(Store.Root, "settings.json"); } }

	public static void Load() {
		try {
			if (!File.Exists(FilePath)) return;
			var d = Json.Map(File.ReadAllText(FilePath));
			if (d.ContainsKey("sound")) Sound = d.Flag("sound");
			if (d.ContainsKey("ambience")) Ambience = d.Flag("ambience");
			// "theme" is from before the new design, where Mono was simply what everybody started with.
			if (d.ContainsKey("look")) Theme = d.Text("look");
			else if (d.ContainsKey("theme") && d.Text("theme") != "Mono") Theme = d.Text("theme");
			// Everybody sees the new year once; Christmas can be picked again after that.
			if (Theme == "Veyra") Theme = "Glasune";
			if (!d.ContainsKey("year") && Theme == "Christmas") Theme = "2027";
			Gift.Day = d.Text("giftday");
			Gift.Snow = d.Text("giftsnow");
			Gift.Block = d.Text("giftblock");
			Gift.Click = d.Text("giftclick");
			Gift.Mine.Clear();
			Gift.Mine.AddRange(d.Text("gifts").Split('|').Where(x => x != ""));
			if (d.ContainsKey("festive")) festive = d.Flag("festive");
			if (d.ContainsKey("calm")) Calm = d.Flag("calm");
			int v;
			int.TryParse(d.Text("best"), out Best);
			if (int.TryParse(d.Text("volume"), out v)) Volume = Math.Max(0, Math.Min(100, v));
		} catch (Exception) { }
	}

	public static void Save() {
		try {
			Directory.CreateDirectory(Store.Root);
			var all = new Dictionary<string, object> { { "sound", Sound }, { "ambience", Ambience }, { "calm", Calm }, { "volume", Volume.ToString() }, { "look", Theme }, { "year", "2027" }, { "best", Best.ToString() }, { "giftday", Gift.Day }, { "gifts", string.Join("|", Gift.Mine) }, { "giftsnow", Gift.Snow }, { "giftblock", Gift.Block }, { "giftclick", Gift.Click } };
			if (festive != null) all["festive"] = festive.Value;
			Store.Write(FilePath, Json.Write(all));
		} catch (Exception) { }
	}
}

class DeviceLogin {
	public string DeviceCode, UserCode, Url, Message;
	public int Interval, Expires;
}

/// Microsoft sign-in by device code. The app id is not in the source: it is read from GLASUNE_MS_CLIENT_ID, an embedded "clientid.txt" resource, or clientid.txt next to the exe. Use your own Azure app id there.
static class Auth {
	static readonly string ClientId = ClientIdValue();
	static string ClientIdValue() {
		string id = Environment.GetEnvironmentVariable("GLASUNE_MS_CLIENT_ID");
		if (!string.IsNullOrEmpty(id)) return id.Trim();
		try {
			using (Stream s = typeof(Auth).Assembly.GetManifestResourceStream("clientid.txt")) {
				if (s != null) using (var r = new StreamReader(s)) { id = r.ReadToEnd().Trim(); if (id != "") return id; }
			}
		} catch (Exception) { }
		try {
			string file = System.IO.Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "clientid.txt");
			if (File.Exists(file)) { id = File.ReadAllText(file).Trim(); if (id != "") return id; }
		} catch (Exception) { }
		return "";
	}
	const string Scope = "XboxLive.signin offline_access";
	const string DeviceUrl = "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode";
	const string TokenUrl = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token";
	const string Form = "application/x-www-form-urlencoded";

	public static DeviceLogin Start() {
		if (ClientId == "") throw new Exception("Microsoft sign-in is off in this build: add your own app id in clientid.txt.");
		string body = "client_id=" + Uri.EscapeDataString(ClientId) + "&scope=" + Uri.EscapeDataString(Scope);
		var r = Web.Send(DeviceUrl, "POST", body, Form);
		if (!r.Ok) throw new Exception("Microsoft sign-in could not start. " + Explain(r.Body));
		var d = Json.Map(r.Body);
		int interval = 5, expires = 900;
		int.TryParse(d.Text("interval"), out interval); if (interval <= 0) interval = 5;
		int.TryParse(d.Text("expires_in"), out expires); if (expires <= 0) expires = 900;
		string url = d.Text("verification_uri");
		if (url == "") url = "https://www.microsoft.com/link";
		return new DeviceLogin { DeviceCode = d.Text("device_code"), UserCode = d.Text("user_code"), Url = url, Message = d.Text("message"), Interval = interval, Expires = expires };
	}

	/// Waits for the person to enter the code, then turns the result into a Minecraft account.
	public static Account SignIn(DeviceLogin d, Func<bool> cancelled) {
		int interval = d.Interval;
		DateTime until = DateTime.UtcNow.AddSeconds(d.Expires);
		while (DateTime.UtcNow < until) {
			if (cancelled != null && cancelled()) throw new Exception("Sign-in cancelled.");
			string form = "grant_type=" + Uri.EscapeDataString("urn:ietf:params:oauth:grant-type:device_code") + "&client_id=" + Uri.EscapeDataString(ClientId) + "&device_code=" + Uri.EscapeDataString(d.DeviceCode);
			var r = Web.Send(TokenUrl, "POST", form, Form);
			if (r.Ok) {
				var t = Json.Map(r.Body);
				return Finish(t.Text("access_token"), t.Text("refresh_token"));
			}
			string err = ErrorOf(r.Body);
			if (err == "authorization_pending") { Thread.Sleep(interval * 1000); continue; }
			if (err == "slow_down") { interval += 5; Thread.Sleep(interval * 1000); continue; }
			if (err == "expired_token") throw new Exception("The sign-in code expired. Try again.");
			if (err == "authorization_declined") throw new Exception("Sign-in was declined.");
			throw new Exception("Microsoft sign-in failed. " + Explain(r.Body));
		}
		throw new Exception("The sign-in code expired. Try again.");
	}

	/// Renews an expired Microsoft token without asking the person again.
	public static void Refresh(Account a) {
		if (string.IsNullOrEmpty(a.Refresh)) throw new Exception("Your Microsoft session expired. Sign in again.");
		string form = "grant_type=refresh_token&client_id=" + Uri.EscapeDataString(ClientId) + "&refresh_token=" + Uri.EscapeDataString(a.Refresh) + "&scope=" + Uri.EscapeDataString(Scope);
		var r = Web.Send(TokenUrl, "POST", form, Form);
		if (!r.Ok) throw new Exception("Your Microsoft session expired. Sign in again.");
		var t = Json.Map(r.Body);
		Account fresh = Finish(t.Text("access_token"), t.Text("refresh_token"));
		a.Name = fresh.Name; a.Access = fresh.Access; a.Refresh = fresh.Refresh; a.Expires = fresh.Expires;
		Accounts.Save();
	}

	static Account Finish(string msAccess, string msRefresh) {
		if (string.IsNullOrEmpty(msAccess)) throw new Exception("Microsoft did not return a token. Try again.");
		var xblReply = Web.Send("https://user.auth.xboxlive.com/user/authenticate", "POST", Json.Write(new Dictionary<string, object> {
			{ "Properties", new Dictionary<string, object> { { "AuthMethod", "RPS" }, { "SiteName", "user.auth.xboxlive.com" }, { "RpsTicket", "d=" + msAccess } } },
			{ "RelyingParty", "http://auth.xboxlive.com" }, { "TokenType", "JWT" }
		}), "application/json");
		if (!xblReply.Ok) throw new Exception("Xbox Live sign-in failed. " + Explain(xblReply.Body));
		var xbl = Json.Map(xblReply.Body);

		var xstsReply = Web.Send("https://xsts.auth.xboxlive.com/xsts/authorize", "POST", Json.Write(new Dictionary<string, object> {
			{ "Properties", new Dictionary<string, object> { { "SandboxId", "RETAIL" }, { "UserTokens", new object[] { xbl.Text("Token") } } } },
			{ "RelyingParty", "rp://api.minecraftservices.com/" }, { "TokenType", "JWT" }
		}), "application/json");
		if (!xstsReply.Ok) {
			var x = SafeMap(xstsReply.Body);
			string xe = x.Text("XErr");
			if (xe == "2148916233") throw new Exception("This Microsoft account has no Xbox profile. Create one at xbox.com first.");
			if (xe == "2148916238") throw new Exception("This is a child account. An adult must add it to your Microsoft family first.");
			if (xe == "2148916235") throw new Exception("Xbox Live is not available in this account's region.");
			if (xe == "2148916227") throw new Exception("This Microsoft account is banned from Xbox Live.");
			throw new Exception("Xbox Live sign-in failed. " + Explain(xstsReply.Body));
		}
		var xsts = Json.Map(xstsReply.Body);
		string uhs = Uhs(xsts);
		if (uhs == "") uhs = Uhs(xbl);

		var mcReply = Web.Send("https://api.minecraftservices.com/authentication/login_with_xbox", "POST", Json.Write(new Dictionary<string, object> {
			{ "identityToken", "XBL3.0 x=" + uhs + ";" + xsts.Text("Token") }
		}), "application/json");
		if (!mcReply.Ok) throw new Exception("Minecraft sign-in failed. " + Explain(mcReply.Body));
		var mc = Json.Map(mcReply.Body);
		string access = mc.Text("access_token");
		long exp = 86400; long.TryParse(mc.Text("expires_in"), out exp); if (exp <= 0) exp = 86400;

		var profReply = Web.Send("https://api.minecraftservices.com/minecraft/profile", "GET", null, null, access);
		if (!profReply.Ok) {
			if (profReply.Code == 404) throw new Exception("This Microsoft account does not own Minecraft: Java Edition.");
			throw new Exception("Could not read the Minecraft profile. " + Explain(profReply.Body));
		}
		var prof = Json.Map(profReply.Body);
		string id = prof.Text("id"), name = prof.Text("name");
		if (id == "" || name == "") throw new Exception("Minecraft did not return a profile. Try again.");
		return new Account { Id = "ms-" + id, Kind = "microsoft", Name = name, Uuid = id, Access = access, Refresh = msRefresh ?? "", Expires = Accounts.Now() + exp - 120 };
	}

	static string Uhs(Dictionary<string, object> d) {
		object dc;
		if (d.TryGetValue("DisplayClaims", out dc)) {
			var m = dc as Dictionary<string, object>;
			if (m != null) foreach (var x in m.Maps("xui")) return x.Text("uhs");
		}
		return "";
	}

	static Dictionary<string, object> SafeMap(string body) {
		try { return Json.Map(body) ?? new Dictionary<string, object>(); } catch (Exception) { return new Dictionary<string, object>(); }
	}

	static string ErrorOf(string body) {
		return SafeMap(body).Text("error");
	}

	static string Explain(string body) {
		var d = SafeMap(body);
		string text = d.Text("error_description");
		if (text == "") text = d.Text("message");
		if (text == "") text = d.Text("error");
		if (text == "") text = d.Text("details");
		if (text == "") text = (body ?? "").Trim();
		if (text.Length > 180) text = text.Substring(0, 180);
		return text;
	}
}

static class Modrinth {
	const string Api = "https://api.modrinth.com/v2/";
	public const string FabricApi = "P7dR8mSH";
	static readonly Dictionary<string, string> IconCache = new Dictionary<string, string>();

	public static List<Hit> Search(string words, string category, string game, string type, int offset) {
		if (type == "") type = Kinds.Mod;
		string facets = "[[\"project_type:" + type + "\"]";
		if (type == Kinds.Mod) facets += ",[\"categories:fabric\"]";
		facets += ",[\"versions:" + game + "\"]";
		if (type == Kinds.Mod && category != "") facets += ",[\"categories:" + category + "\"]";
		facets += "]";
		var d = Json.Map(Web.Get(Api + "search?limit=20&offset=" + offset + "&index=" + (words == "" ? "downloads" : "relevance") + "&query=" + Uri.EscapeDataString(words) + "&facets=" + Uri.EscapeDataString(facets)));
		return d.Maps("hits").Select(h => new Hit {
			Project = h.Text("project_id"), Title = h.Text("title"), About = h.Text("description"), Author = h.Text("author"),
			Icon = h.Text("icon_url"), Type = h.Text("project_type"), Downloads = ParseLong(h.Text("downloads"))
		}).ToList();
	}

	static long ParseLong(string s) { long v = 0; long.TryParse(s, out v); return v; }

	/// The logo of a project, looked up once and kept for the session.
	public static string Icon(string project) {
		if (string.IsNullOrEmpty(project)) return "";
		lock (IconCache) { if (IconCache.ContainsKey(project)) return IconCache[project]; }
		string url = "";
		try { url = Json.Map(Web.Get(Api + "project/" + project)).Text("icon_url"); } catch (Exception) { }
		lock (IconCache) IconCache[project] = url;
		return url;
	}

	static readonly string[] Speed = { "AANobbMI", "gvQqBUqZ", "5ZwdcRci", "uXXizFIs" };

	/// Sodium, Lithium, ImmediatelyFast and FerriteCore. False when Modrinth could not be reached, to try again next time.
	public static bool Boost(Instance i) {
		bool all = true;
		foreach (string id in Speed) {
			try {
				Install(i, id, "", "", new HashSet<string>());
			} catch (Exception e) {
				if (e.Message.IndexOf("has no build") < 0) all = false;
			}
		}
		return all;
	}

	/// The newest build for this instance, plus whatever it cannot run without.
	public static void Install(Instance i, string project, string title, string icon, HashSet<string> seen) {
		if (!seen.Add(project) || i.Mods.Any(m => m.Project == project)) return;
		var about = Json.Map(Web.Get(Api + "project/" + project));
		if (title == "") title = about.Text("title");
		if (icon == "") icon = about.Text("icon_url");
		string type = about.Text("project_type");
		string kind = type == "resourcepack" ? Kinds.Pack : type == "shader" ? Kinds.Shader : Kinds.Mod;
		string url = Api + "project/" + project + "/version?game_versions=" + Uri.EscapeDataString("[\"" + i.Game + "\"]");
		if (kind == Kinds.Mod) url += "&loaders=" + Uri.EscapeDataString("[\"fabric\"]");
		var builds = Json.List(Web.Get(url)).Cast<Dictionary<string, object>>().ToList();
		if (builds.Count == 0) throw new Exception(title + " has no build for Minecraft " + i.Game + ".");
		var best = builds.FirstOrDefault(b => b.Text("version_type") == "release") ?? builds[0];
		var files = best.Maps("files").ToList();
		var file = files.FirstOrDefault(f => f.Flag("primary")) ?? files[0];
		foreach (var need in best.Maps("dependencies")) {
			string id = need.Text("project_id");
			if (need.Text("dependency_type") != "required" || id == "" || i.Mods.Any(m => m.Project == id)) continue;
			Install(i, id, "", "", seen);
		}
		// The name comes from the internet: only its last part, and only a normal content file.
		string name = Path.GetFileName(file.Text("filename"));
		bool fits = kind == Kinds.Mod ? name.EndsWith(".jar") : (name.EndsWith(".zip") || name.EndsWith(".mcpack"));
		if (!fits || name.IndexOfAny(Path.GetInvalidFileNameChars()) >= 0) throw new Exception(title + " is not a normal content file.");
		string folder = Kinds.Folder(i, kind);
		Directory.CreateDirectory(folder);
		Web.File(file.Text("url"), Path.Combine(folder, name), ((Dictionary<string, object>) file["hashes"]).Text("sha1"));
		i.Mods.Add(new Mod { File = name, Title = title, Project = project, Icon = icon, Kind = kind, On = true });
		i.Save();
	}
}

/// Reads from Fabric's own report which mods refuse each other.
static class Clashes {
	/// Mod ids to turn off, each with the name of what it does not run with. Only the last start counts.
	public static Dictionary<string, string> Find(string[] log) {
		int from = Array.FindLastIndex(log, l => l.StartsWith("--- "));
		var bad = new Dictionary<string, string>();
		for (int n = Math.Max(0, from); n < log.Length; n++) {
			var m = Regex.Match(log[n], "^\\s*- Mod '[^']+' \\(([a-z0-9_-]+)\\) \\S+ is incompatible with .*mod '([^']+)' \\(([a-z0-9_-]+)\\)");
			if (!m.Success) continue;
			string id = m.Groups[1].Value, other = m.Groups[2].Value;
			// The one that has already been picked goes, not both.
			if (bad.ContainsKey(m.Groups[3].Value) || m.Groups[3].Value == "minecraft") continue;
			bad[id] = bad.ContainsKey(id) ? bad[id] + " or " + other : other;
		}
		return bad;
	}

	/// One plain sentence on why the game did not run, or "" when the log does not tell.
	public static string Why(string[] log) {
		int from = Math.Max(0, Array.FindLastIndex(log, l => l.StartsWith("--- ")));
		string[] now = log.Skip(from).Where(l => l.IndexOf("accessToken", StringComparison.OrdinalIgnoreCase) < 0).ToArray();
		string all = string.Join("\n", now);
		if (all.Contains("Could not reserve enough space") || all.Contains("Invalid maximum heap size")) return "Your PC does not have that much free memory. Lower Memory in this instance's settings.";
		if (all.Contains("OutOfMemoryError") || all.Contains("insufficient memory for the Java Runtime")) return "Minecraft ran out of memory. Close other programs or change Memory in this instance's settings.";
		if (all.Contains("UnsupportedClassVersionError")) return "A mod needs a newer Java than this Minecraft version uses. Update or turn off the mod you added last.";
		if (all.Contains("Pixel format not accelerated") || all.Contains("does not appear to support OpenGL")) return "Your graphics driver did not start. Update it, then restart your PC.";
		var m = Regex.Match(all, "Mod '([^']+)' \\([a-z0-9_-]+\\) \\S+ requires (.+?) of (?:mod )?'?([^',\\n(]+)'?[^\\n]*?, (which is missing|but only the wrong version)");
		if (m.Success) return m.Groups[1].Value + " needs " + (m.Groups[4].Value == "which is missing" ? "" : "another version of ") + m.Groups[3].Value.Trim() + ". Add it under Mods, or turn " + m.Groups[1].Value + " off.";
		m = Regex.Match(all, "(?:from mod|provided by) '?([a-z][a-z0-9_-]+)'?", RegexOptions.RightToLeft);
		if (m.Success && m.Groups[1].Value != "minecraft" && m.Groups[1].Value != "java" && Regex.IsMatch(all, "Mixin\\w*(Exception|Error)|InjectionError|entrypoint")) return "The mod \"" + m.Groups[1].Value + "\" stopped the start. Update it or turn it off.";
		string line = now.LastOrDefault(l => l.StartsWith("Caused by:")) ?? now.LastOrDefault(l => Regex.IsMatch(l, "\\w(Exception|Error)\\b"));
		if (line == null) return "";
		line = Regex.Replace(line, "^(\\[[^\\]]*\\]\\s*:?\\s*)+|^Caused by:\\s*", "").Trim();
		return line.Length > 160 ? line.Substring(0, 157) + "..." : line;
	}

	/// The jar in this instance that carries the mod with this id.
	public static Mod Owner(Instance i, string id) {
		foreach (Mod m in i.Mods.Where(x => x.Kind == Kinds.Mod && x.On)) {
			try {
				using (ZipArchive z = ZipFile.OpenRead(Kinds.Place(i, m))) {
					var e = z.GetEntry("fabric.mod.json");
					if (e == null) continue;
					using (var r = new StreamReader(e.Open())) if (Regex.IsMatch(r.ReadToEnd(), "\"id\"\\s*:\\s*\"" + Regex.Escape(id) + "\"")) return m;
				}
			} catch (Exception) { }
		}
		return null;
	}
}

/// Starts Minecraft itself, with Fabric and the instance's files, without the official launcher.
static class Game {
	public static Process Start(Instance i, Account account, Action<string, double> tell) {
		string log = Path.Combine(Store.Root, "launch.log");
		try { Directory.CreateDirectory(Store.Root); } catch (Exception) { }
		string fabricId = Store.Prepare(i, (text, part) => tell(text, Math.Min(0.2, part * 0.2)));
		string baseFile = Path.Combine(Store.Minecraft, "versions", i.Game, i.Game + ".json");
		if (!File.Exists(baseFile)) {
			tell("Checking Minecraft " + i.Game, 0.22);
			FetchVersion(i.Game, baseFile);
		}
		var baseJson = Json.Map(File.ReadAllText(baseFile));
		string fabricFile = Path.Combine(Store.Minecraft, "versions", fabricId, fabricId + ".json");
		var childJson = File.Exists(fabricFile) ? Json.Map(File.ReadAllText(fabricFile)) : new Dictionary<string, object>();

		// Client jar for the base game.
		string clientJar = Path.Combine(Store.Minecraft, "versions", i.Game, i.Game + ".jar");
		if (!File.Exists(clientJar)) {
			var dl = (Dictionary<string, object>) ((Dictionary<string, object>) baseJson["downloads"])["client"];
			tell("Downloading Minecraft " + i.Game, 0.25);
			Web.File(dl.Text("url"), clientJar, dl.Text("sha1"));
		}

		// Libraries from both the Fabric profile and the base game.
		tell("Checking libraries", 0.28);
		var libs = new List<Dictionary<string, object>>();
		var names = new HashSet<string>();
		foreach (var lib in childJson.Maps("libraries").Concat(baseJson.Maps("libraries"))) {
			string n = lib.Text("name");
			if (n != "" && !names.Add(n)) continue;
			if (!Allowed(lib)) continue;
			libs.Add(lib);
		}
		string libRoot = Path.Combine(Store.Minecraft, "libraries");
		var jobs = new List<Download>();
		var entries = new List<string>();
		foreach (var lib in libs) {
			string path, url, sha1; long size;
			if (!LibPath(lib, out path, out url, out sha1, out size)) continue;
			string local = Path.Combine(libRoot, path.Replace('/', Path.DirectorySeparatorChar));
			entries.Add(local);
			if (!File.Exists(local) || (size > 0 && new FileInfo(local).Length != size)) jobs.Add(new Download { Url = url, To = local, Sha1 = sha1, Size = size });
		}
		Run(jobs, "Downloading libraries", 0.28, 0.48, tell);

		// Natives (Windows DLLs) come out of the library jars marked for Windows.
		string natives = Path.Combine(Store.Minecraft, "versions", i.Game, "natives");
		Directory.CreateDirectory(natives);
		foreach (var lib in libs) {
			string n = lib.Text("name");
			if (n.IndexOf("natives-windows", StringComparison.OrdinalIgnoreCase) < 0) continue;
			if (n.IndexOf("natives-windows-arm64", StringComparison.OrdinalIgnoreCase) >= 0 || n.IndexOf("natives-windows-x86", StringComparison.OrdinalIgnoreCase) >= 0) continue;
			string path, url, sha1; long size;
			if (!LibPath(lib, out path, out url, out sha1, out size)) continue;
			Extract(Path.Combine(libRoot, path.Replace('/', Path.DirectorySeparatorChar)), natives);
		}

		// Assets: index and every object the game asks for.
		tell("Checking assets", 0.5);
		string assetsDir = Path.Combine(Store.Minecraft, "assets");
		string indexName = baseJson.Text("assets");
		var idx = baseJson["assetIndex"] as Dictionary<string, object>;
		if (idx == null) throw new Exception("Minecraft " + i.Game + " has no asset index.");
		if (indexName == "") indexName = idx.Text("id");
		string indexFile = Path.Combine(assetsDir, "indexes", indexName + ".json");
		if (!File.Exists(indexFile)) {
			Directory.CreateDirectory(Path.GetDirectoryName(indexFile));
			Web.File(idx.Text("url"), indexFile, idx.Text("sha1"));
		}
		var index = Json.Map(File.ReadAllText(indexFile));
		var assetJobs = new List<Download>();
		var seenHash = new HashSet<string>();
		string objectsDir = Path.Combine(assetsDir, "objects");
		object objMap;
		if (index.TryGetValue("objects", out objMap) && objMap is Dictionary<string, object>) {
			foreach (var kv in (Dictionary<string, object>) objMap) {
				var o = kv.Value as Dictionary<string, object>;
				if (o == null) continue;
				string hash = o.Text("hash");
				if (hash.Length < 3 || !seenHash.Add(hash)) continue;
				string to = Path.Combine(objectsDir, hash.Substring(0, 2), hash);
				if (!File.Exists(to)) assetJobs.Add(new Download { Url = "https://resources.download.minecraft.net/" + hash.Substring(0, 2) + "/" + hash, To = to, Sha1 = hash });
			}
		}
		Run(assetJobs, "Downloading assets", 0.5, 0.86, tell);

		// Java: the version the game asks for, or the nearest newer one.
		tell("Finding Java", 0.88);
		int major = 21;
		object jv;
		if (baseJson.TryGetValue("javaVersion", out jv)) {
			var jd = jv as Dictionary<string, object>;
			if (jd != null) int.TryParse(jd.Text("majorVersion"), out major);
		}
		string java = FindJava(major);
		if (java == "") throw new Exception("Minecraft " + i.Game + " needs Java " + major + ". Install Java " + major + " or set JAVA_HOME.");

		// Arguments.
		tell("Building launch command", 0.92);
		var map = new Dictionary<string, string>();
		map["natives_directory"] = natives;
		map["launcher_name"] = "Glasune Launcher";
		map["launcher_version"] = Update.Version;
		map["library_directory"] = libRoot;
		map["classpath_separator"] = ";";
		map["classpath"] = string.Join(";", entries.Concat(new[] { clientJar }).ToArray());
		map["version_name"] = fabricId;
		map["auth_player_name"] = account.Name;
		map["game_directory"] = i.Folder;
		map["assets_root"] = assetsDir;
		map["assets_index_name"] = indexName;
		map["auth_uuid"] = account.Uuid;
		map["auth_access_token"] = account.Offline ? "0" : account.Access;
		map["clientid"] = account.Offline ? "" : "";
		map["auth_xuid"] = "";
		map["user_type"] = account.Offline ? "legacy" : "msa";
		map["version_type"] = baseJson.Text("type") == "" ? "release" : baseJson.Text("type");
		map["user_properties"] = "{}";

		var jvm = new List<string> { "-Xms512M", "-Xmx" + i.Memory + "M" };
		if (i.Legit) jvm.Add("-Dglasune.edition=legit");
		AddArgs(jvm, baseJson, "arguments", "jvm", map);
		AddArgs(jvm, childJson, "arguments", "jvm", map);
		var gameArgs = new List<string>();
		AddArgs(gameArgs, baseJson, "arguments", "game", map);
		AddArgs(gameArgs, childJson, "arguments", "game", map);

		if (i.Vulkan && (i.Game == "26.2" || i.Game == "26.3")) { gameArgs.Add("--graphicsBackend"); gameArgs.Add("vulkan"); }

		string mainClass = childJson.Text("mainClass");
		if (mainClass == "") mainClass = baseJson.Text("mainClass");
		if (mainClass == "") throw new Exception("Minecraft " + i.Game + " has no main class.");
		gameArgs.Insert(0, mainClass);

		var all = new List<string>(jvm);
		all.AddRange(gameArgs);
		string line = string.Join(" ", all.Select(Quote).ToArray());
		var psi = new ProcessStartInfo(java) {
			UseShellExecute = false, CreateNoWindow = true, WorkingDirectory = i.Folder,
			Arguments = line, RedirectStandardOutput = true, RedirectStandardError = true
		};
		Directory.CreateDirectory(i.Folder);
		// The access token signs you in; it never goes into the log, and older logs lose theirs.
		string secret = account.Offline ? "" : account.Access ?? "";
		Func<string, string> clean = text => secret.Length > 8 ? text.Replace(secret, "(hidden)") : text;
		try {
			if (File.Exists(log)) {
				string old = File.ReadAllText(log), safe = Regex.Replace(old, "(--accessToken\\s+\"?)[^\\s\"]{9,}", "$1(hidden)");
				if (safe.Length > 2000000) safe = safe.Substring(safe.Length - 1000000);
				if (safe != old) File.WriteAllText(log, safe);
			}
		} catch (Exception) { }
		try { File.AppendAllText(log, "--- " + DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss") + " " + i.Name + " as " + account.Name + " ---\r\n" + java + " " + clean(line) + "\r\n"); } catch (Exception) { }
		var p = new Process { StartInfo = psi };
		object gate = new object();
		Action<string> write = delegate(string text) {
			try { lock (gate) File.AppendAllText(log, clean(text) + "\r\n"); } catch (Exception) { }
		};
		p.OutputDataReceived += delegate(object s, DataReceivedEventArgs e) { if (e.Data != null) write(e.Data); };
		p.ErrorDataReceived += delegate(object s, DataReceivedEventArgs e) { if (e.Data != null) write(e.Data); };
		tell("Starting Minecraft", 0.96);
		if (!p.Start()) throw new Exception("Java could not start.");
		p.BeginOutputReadLine();
		p.BeginErrorReadLine();
		tell("Running", 1);
		return p;
	}

	class Download { public string Url, To, Sha1; public long Size; }

	static void Run(List<Download> jobs, string label, double from, double to, Action<string, double> tell) {
		if (jobs.Count == 0) return;
		int done = 0, total = jobs.Count;
		var po = new ParallelOptions { MaxDegreeOfParallelism = 8 };
		Parallel.ForEach(jobs, po, delegate(Download j) {
			Directory.CreateDirectory(Path.GetDirectoryName(j.To));
			Web.File(j.Url, j.To, j.Sha1);
			int n = Interlocked.Increment(ref done);
			if (n == total || n % 8 == 0) tell(label + " " + n + "/" + total, from + (to - from) * n / total);
		});
	}

	static void FetchVersion(string game, string baseFile) {
		var manifest = Json.Map(Web.Get("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"));
		foreach (var v in manifest.Maps("versions")) {
			if (v.Text("id") != game) continue;
			Directory.CreateDirectory(Path.GetDirectoryName(baseFile));
			Store.Write(baseFile, Web.Get(v.Text("url")));
			return;
		}
		throw new Exception("Minecraft " + game + " is not in Mojang's version list.");
	}

	static void Extract(string jar, string natives) {
		if (!File.Exists(jar)) return;
		try {
			using (var zip = System.IO.Compression.ZipFile.OpenRead(jar)) {
				foreach (var e in zip.Entries) {
					if (!e.FullName.EndsWith(".dll", StringComparison.OrdinalIgnoreCase)) continue;
					string to = Path.Combine(natives, Path.GetFileName(e.FullName));
					if (File.Exists(to) && new FileInfo(to).Length == e.Length) continue;
					e.ExtractToFile(to, true);
				}
			}
		} catch (Exception) {
			// A jar that will not open is reported by the game itself; keep trying the rest.
		}
	}

	static bool LibPath(Dictionary<string, object> lib, out string path, out string url, out string sha1, out long size) {
		path = url = sha1 = ""; size = 0;
		object dlo;
		if (lib.TryGetValue("downloads", out dlo)) {
			var dl = dlo as Dictionary<string, object>;
			if (dl != null) {
				object ao;
				if (dl.TryGetValue("artifact", out ao)) {
					var art = ao as Dictionary<string, object>;
					if (art != null && art.Text("path") != "") {
						path = art.Text("path"); url = art.Text("url"); sha1 = art.Text("sha1");
						long.TryParse(art.Text("size"), out size);
						return true;
					}
				}
			}
		}
		string name = lib.Text("name");
		if (name == "") return false;
		string ext = "jar";
		int at = name.IndexOf('@');
		if (at >= 0) { ext = name.Substring(at + 1); name = name.Substring(0, at); }
		string[] parts = name.Split(':');
		if (parts.Length < 3) return false;
		string group = parts[0], artifact = parts[1], version = parts[2], classifier = parts.Length > 3 ? parts[3] : null;
		path = group.Replace('.', '/') + "/" + artifact + "/" + version + "/" + artifact + "-" + version + (classifier != null ? "-" + classifier : "") + "." + ext;
		string baseUrl = lib.Text("url");
		if (baseUrl == "") baseUrl = "https://libraries.minecraft.net/";
		url = baseUrl.TrimEnd('/') + "/" + path;
		return true;
	}

	static void AddArgs(List<string> list, Dictionary<string, object> json, string section, string key, Dictionary<string, string> map) {
		object so;
		if (!json.TryGetValue(section, out so)) return;
		var sd = so as Dictionary<string, object>;
		if (sd == null) return;
		object ko;
		if (!sd.TryGetValue(key, out ko)) return;
		var items = ko as System.Collections.IEnumerable;
		if (items == null || ko is string) return;
		foreach (object item in items) {
			string raw = item as string;
			if (raw != null) { list.Add(Fill(raw, map)); continue; }
			var entry = item as Dictionary<string, object>;
			if (entry == null || !Allowed(entry)) continue;
			object val;
			if (!entry.TryGetValue("value", out val) || val == null) continue;
			string one = val as string;
			if (one != null) { list.Add(Fill(one, map)); continue; }
			var many = val as System.Collections.IEnumerable;
			if (many == null) continue;
			foreach (object v in many) if (v != null) list.Add(Fill(v.ToString(), map));
		}
	}

	static string Fill(string s, Dictionary<string, string> map) {
		return Regex.Replace(s, @"\$\{([A-Za-z0-9_]+)\}", delegate(Match m) {
			string v;
			return map.TryGetValue(m.Groups[1].Value, out v) ? v : "";
		});
	}

	static bool Allowed(Dictionary<string, object> entry) {
		object ro;
		if (!entry.TryGetValue("rules", out ro)) return true;
		var rules = ro as System.Collections.IEnumerable;
		if (rules == null) return true;
		bool allow = false;
		foreach (object item in rules) {
			var rule = item as Dictionary<string, object>;
			if (rule == null || !RuleFits(rule)) continue;
			allow = rule.Text("action") == "allow";
		}
		return allow;
	}

	static bool RuleFits(Dictionary<string, object> rule) {
		object o;
		if (rule.TryGetValue("os", out o)) {
			var os = o as Dictionary<string, object>;
			if (os != null) {
				string name = os.Text("name");
				if (name != "" && name != "windows") return false;
				string arch = os.Text("arch");
				if (arch != "" && !(arch == "x86_64" || arch == "amd64" || arch == "x64")) return false;
			}
		}
		if (rule.TryGetValue("features", out o)) {
			var f = o as Dictionary<string, object>;
			if (f != null && f.Count > 0) return false;
		}
		return true;
	}

	static string Quote(string a) {
		if (a.Length > 0 && a.IndexOfAny(new[] { ' ', '\t', '"' }) < 0) return a;
		var sb = new StringBuilder("\"");
		int back = 0;
		foreach (char c in a) {
			if (c == '\\') back++;
			else if (c == '"') { sb.Append('\\', back * 2 + 1); sb.Append('"'); back = 0; }
			else { if (back > 0) { sb.Append('\\', back); back = 0; } sb.Append(c); }
		}
		sb.Append('\\', back * 2); sb.Append('"');
		return sb.ToString();
	}

	public static string FindJava(int major) {
		var exes = new List<string>();
		string pf = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
		string pf86 = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86);
		string local = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
		var parents = new List<string> {
			Path.Combine(pf, "Java"), Path.Combine(pf, "Eclipse Adoptium"), Path.Combine(pf, "Microsoft"), Path.Combine(pf, "Zulu"),
			Path.Combine(pf, "BellSoft"), Path.Combine(pf, "Amazon Corretto"), Path.Combine(pf, "AdoptOpenJDK"),
			Path.Combine(pf86, "Java"), Path.Combine(local, "Programs"), Path.Combine(Store.Minecraft, "runtime"),
			Path.Combine(pf, "Minecraft Launcher", "runtime")
		};
		foreach (string parent in parents) {
			if (!Directory.Exists(parent)) continue;
			try { foreach (string dir in Directory.GetDirectories(parent)) exes.Add(Path.Combine(dir, "bin", "javaw.exe")); } catch (Exception) { }
		}
		string jh = Environment.GetEnvironmentVariable("JAVA_HOME");
		if (!string.IsNullOrEmpty(jh)) exes.Add(Path.Combine(jh, "bin", "javaw.exe"));
		string pathVar = Environment.GetEnvironmentVariable("PATH") ?? "";
		foreach (string p in pathVar.Split(';')) if (p.Trim() != "") exes.Add(Path.Combine(p.Trim(), "javaw.exe"));

		string exact = null, newer = null; int newerMajor = int.MaxValue;
		foreach (string exe in exes) {
			if (!File.Exists(exe)) continue;
			int v = 0;
			int.TryParse(JavaMajor(exe), out v);
			if (v == major && exact == null) exact = exe;
			if (v >= major && v < newerMajor) { newer = exe; newerMajor = v; }
		}
		return exact ?? newer ?? "";
	}

	static string JavaMajor(string javaw) {
		try {
			string dir = Path.GetFileName(Path.GetDirectoryName(Path.GetDirectoryName(javaw)));
			var m = Regex.Match(dir, @"(?:jdk|jre|java)[-_]?(\d+)", RegexOptions.IgnoreCase);
			if (m.Success) return m.Groups[1].Value;
		} catch (Exception) { }
		try {
			string javaExe = Path.Combine(Path.GetDirectoryName(javaw), "java.exe");
			if (!File.Exists(javaExe)) return "";
			var psi = new ProcessStartInfo(javaExe, "-version") { UseShellExecute = false, CreateNoWindow = true, RedirectStandardError = true, RedirectStandardOutput = true };
			using (var p = Process.Start(psi)) {
				string text = p.StandardError.ReadToEnd();
				p.WaitForExit(4000);
				var m = Regex.Match(text, @"version\s+""(?:1\.)?(\d+)");
				if (m.Success) return m.Groups[1].Value;
			}
		} catch (Exception) { }
		return "";
	}
}
