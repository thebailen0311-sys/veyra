using System;
using System.Collections.Generic;
using System.Linq;

/// One present a day from the Christmas chest. Each one is something to keep: colours, snow, a block or a click effect.
class Gift {
	public string Id, Kind, Name, About, Picture;

	Gift(string kind, string name, string about, string picture) {
		Kind = kind;
		Name = name;
		Id = kind + ":" + name;
		About = about;
		Picture = picture;
	}

	public static readonly Gift[] All = {
		new Gift("snow", "Golden snow", "The snow in the launcher falls in gold.", "item/gold_nugget"),
		new Gift("look", "Candy Cane", "New colours for the whole launcher.", "item/sugar"),
		new Gift("click", "Cookies", "Every click throws cookie crumbs.", "item/cookie"),
		new Gift("block", "Diamond", "The crystal now floats over a diamond block.", "item/diamond"),
		new Gift("look", "Aurora", "New colours for the whole launcher.", "item/ender_pearl"),
		new Gift("snow", "Rainbow snow", "Every flake in its own colour.", "item/firework_star"),
		new Gift("click", "Snowballs", "Every click bursts like a snowball.", "item/snowball"),
		new Gift("block", "Emerald", "The crystal now floats over an emerald block.", "item/emerald"),
		new Gift("look", "Gingerbread", "New colours for the whole launcher.", "item/bread"),
		new Gift("block", "Gold", "The crystal now floats over a gold block.", "item/gold_ingot"),
		new Gift("look", "Midnight", "New colours for the whole launcher.", "item/clock"),
		new Gift("click", "Diamonds", "Every click throws diamonds.", "item/diamond"),
	};

	/// What was found so far, and the day the last one was opened.
	public static readonly List<string> Mine = new List<string>();
	public static string Day = "", Snow = "", Block = "", Click = "";
	/// The clock; the test turns it forward.
	public static Func<DateTime> Clock = () => DateTime.Now;

	static string Today {
		get { return Clock().ToString("yyyy-MM-dd", System.Globalization.CultureInfo.InvariantCulture); }
	}

	/// A clock set back does not give the same day twice.
	public static bool Waiting {
		get { return string.CompareOrdinal(Today, Day) > 0; }
	}

	public static string Until {
		get {
			var left = Clock().Date.AddDays(1) - Clock();
			return left.TotalHours >= 1 ? (int) left.TotalHours + " h " + left.Minutes + " min" : Math.Max(1, left.Minutes) + " min";
		}
	}

	/// Today's present, or null when there is nothing left to find.
	public static Gift Open() {
		Day = Today;
		Gift g = All.FirstOrDefault(x => !Mine.Contains(x.Id));
		if (g != null) Mine.Add(g.Id);
		Prefs.Save();
		return g;
	}

	public void Use() {
		if (Kind == "snow") Snow = Name;
		else if (Kind == "block") Block = Name;
		else if (Kind == "click") Click = Name;
		else {
			Prefs.Theme = Name;
			Look.Pick(Name);
		}
		Prefs.Save();
	}

	public static bool Has(string kind, string name) {
		return Mine.Contains(kind + ":" + name);
	}
}
