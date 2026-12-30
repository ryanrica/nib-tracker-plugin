package com.nibtracker;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Experience;

/**
 * Goals from the server's settings, and their progress worked out from what the plugin can see. Only these built-in goal
 * types are worked out here (skill level, skill XP, base level, kill count, collection log item, quest, item owned); for
 * any other type the server's own progress is shown. The server only ever sends parameters, never logic.
 * Kept free of client calls so it can be unit tested.
 */
final class GoalProgress
{
	private GoalProgress()
	{
	}

	/** One goal as the web app published it. */
	static final class Goal
	{
		final String id;
		final String title;
		final String type;
		final JsonObject params;
		final double target;
		final double current;
		final double progress;
		final boolean done;
		final int points;
		/* One line on what the goal is, from the web app (e.g. a combat achievement's task), or empty. */
		final String info;
		/* How to get there (for goals tied to a boss or monster), from the web app, or empty. */
		String travel = "";
		/* The main goal this one is part of (Base 80 for 80 Smithing), or empty. */
		String parent = "";
		/* For a main goal: how many of its parts the web app counts as done, and how many there are. */
		int partsDone;
		int partsTotal;

		Goal(String id, String title, String type, JsonObject params, double target, double current, double progress, boolean done, int points,
			String info)
		{
			this.id = id;
			this.title = title;
			this.type = type;
			this.params = params;
			this.target = target;
			this.current = current;
			this.progress = progress;
			this.done = done;
			this.points = points;
			this.info = info;
		}

		String str(String key)
		{
			JsonElement v = params.get(key);
			return v != null && v.isJsonPrimitive() ? v.getAsString() : "";
		}

		/* The item's id from the web app (already the charged item for inert ones), or 0 when it sent none. */
		int itemId()
		{
			return (int) num("itemId", 0);
		}

		double num(String key, double fallback)
		{
			JsonElement v = params.get(key);
			return v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber() ? v.getAsDouble() : fallback;
		}
	}

	/** What the plugin has seen this session. Names are lower case; skills by their RuneLite name. */
	static final class Facts
	{
		final Map<String, Long> xp = new HashMap<>();
		final Map<String, Integer> levels = new HashMap<>();
		final Map<String, Integer> kc = new HashMap<>();
		final Set<String> clog = new HashSet<>();
		final Map<String, String> quests = new HashMap<>();
		final Map<String, Long> bank = new HashMap<>();
		final Map<String, Long> carried = new HashMap<>();
		boolean bankSeen;
		Map<String, String> kcAliases = Collections.emptyMap();

		int kcFor(String boss)
		{
			Integer n = kc.get(metric(boss, kcAliases));
			return n == null ? -1 : n;
		}
	}

	/**
	 * A goal's state for display. progress is 0..1, or -1 when there's nothing to measure. detail is the short value
	 * ("73 / 80"), hint what's left ("1,234,567 XP left"); either may be empty.
	 */
	static final class Result
	{
		final double progress;
		final String detail;
		final String hint;
		final boolean done;

		Result(double progress, String detail, String hint, boolean done)
		{
			this.progress = progress;
			this.detail = detail;
			this.hint = done ? "" : hint;
			this.done = done;
		}
	}

	/** The panel section a goal type goes in, in display order. */
	/* At most this many goals are read from the server (main goals with their parts). */
	static final int MAX_GOALS = 150;

	static final String[] CATEGORIES = {"Skills", "Quests", "Bosses", "Collection log", "Items", "Achievement diaries", "Combat achievements", "Other"};

	static String category(String type)
	{
		switch (type)
		{
			case "skill_level":
			case "skill_xp":
			case "base_level":
				return "Skills";
			case "quest":
				return "Quests";
			case "kc":
				return "Bosses";
			case "clog_item":
				return "Collection log";
			case "item_owned":
				return "Items";
			case "diary_task":
			case "diary_tier":
				return "Achievement diaries";
			case "combat_achievement":
				return "Combat achievements";
			default:
				return "Other";
		}
	}

	/** Reads settings.goals. Anything malformed is skipped. */
	static List<Goal> parse(JsonElement goals)
	{
		List<Goal> out = new ArrayList<>();
		if (goals == null || !goals.isJsonArray())
		{
			return out;
		}
		for (JsonElement e : (JsonArray) goals)
		{
			if (!e.isJsonObject())
			{
				continue;
			}
			JsonObject o = e.getAsJsonObject();
			String id = text(o, "id");
			String type = text(o, "type");
			if (id.isEmpty() || type.isEmpty())
			{
				continue;
			}
			JsonElement p = o.get("params");
			JsonObject params = p != null && p.isJsonObject() ? p.getAsJsonObject() : new JsonObject();
			String title = text(o, "title").isEmpty() ? "Goal" : text(o, "title"), boss = text(params, "boss");
			// The website can name a goal by the hiscores' key: "500 the_corrupted_gauntlet kc".
			title = boss.isEmpty() ? title : title.replace(boss, BossIcon.name(boss));
			Goal goal = new Goal(id, title, type, params,
				number(o, "target", -1), number(o, "current", -1), number(o, "progress", -1),
				o.has("done") && o.get("done").isJsonPrimitive() && o.get("done").getAsBoolean(), (int) number(o, "points", 0), text(o, "info"));
			goal.parent = text(o, "parent");
			goal.travel = text(o, "travel");
			JsonElement parts = o.get("parts");
			if (parts != null && parts.isJsonArray() && parts.getAsJsonArray().size() == 2)
			{
				goal.partsDone = (int) Math.max(0, number(parts.getAsJsonArray(), 0));
				goal.partsTotal = (int) Math.max(0, number(parts.getAsJsonArray(), 1));
			}
			out.add(goal);
			if (out.size() >= MAX_GOALS)
			{
				break;
			}
		}
		return out;
	}

	/** Works out a goal's progress. A goal the server says is done stays done. */
	static Result compute(Goal g, Facts f)
	{
		Result r = local(g, f);
		if (r == null)
		{
			r = fromServer(g);
		}
		return g.done && !r.done ? new Result(1, r.detail, "", true) : r;
	}

	/**
	 * Records whether a goal is done now and says if it has just completed: it was seen not done earlier this session
	 * and is done now, and hasn't been announced before. A goal already done the first time it's seen (at login, or
	 * when it first arrives from the server) never counts, so logging in doesn't bring up old pop-ups.
	 */
	static boolean justCompleted(Map<String, Boolean> wasDone, Set<String> announced, String id, boolean done)
	{
		Boolean before = wasDone.put(id, done);
		return Boolean.FALSE.equals(before) && done && announced.add(id);
	}

	private static Result local(Goal g, Facts f)
	{
		switch (g.type)
		{
			case "skill_level":
			{
				String skill = skillKey(g.str("skill"));
				int target = (int) g.num("level", g.target);
				Long xp = f.xp.get(skill);
				Integer level = f.levels.get(skill);
				if (xp == null || level == null || target < 1)
				{
					return null;
				}
				return new Result(ratio(xp, xpFor(target)), level + " / " + target, toGo(xpFor(target) - xp, " XP left"), level >= target);
			}
			case "skill_xp":
			{
				Long xp = f.xp.get(skillKey(g.str("skill")));
				double target = g.num("xp", g.target);
				if (xp == null || target <= 0)
				{
					return null;
				}
				return new Result(ratio(xp, target), compact(xp) + " / " + compact(target), toGo(target - xp, " XP left"), xp >= target);
			}
			case "base_level":
			{
				int target = (int) g.num("level", g.target);
				if (f.levels.isEmpty() || target < 1)
				{
					return null;
				}
				double sum = 0;
				int lowest = Integer.MAX_VALUE;
				int below = 0;
				long xpLeft = 0;
				for (Map.Entry<String, Integer> s : f.levels.entrySet())
				{
					lowest = Math.min(lowest, s.getValue());
					long xp = f.xp.getOrDefault(s.getKey(), 0L);
					sum += ratio(xp, xpFor(target));
					if (s.getValue() < target)
					{
						below++;
						xpLeft += Math.max(0, xpFor(target) - xp);
					}
				}
				String hint = below == 0 ? "" : below + (below == 1 ? " skill" : " skills") + " below " + target + "  ·  " + fmt(xpLeft) + " XP left";
				return new Result(sum / f.levels.size(), "Lowest " + lowest, hint, lowest >= target);
			}
			case "kc":
			{
				double target = g.num("count", g.target);
				int seen = f.kcFor(g.str("boss"));
				if (target <= 0 || (seen < 0 && g.current < 0))
				{
					return null;
				}
				double count = Math.max(seen, g.current);
				return new Result(ratio(count, target), fmt(count) + " / " + fmt(target), toGo(target - count, " kills left"), count >= target);
			}
			case "clog_item":
			{
				if (!f.clog.contains(g.str("item").toLowerCase(Locale.ROOT)))
				{
					return null;
				}
				return new Result(1, "Obtained", "", true);
			}
			case "quest":
			{
				String state = f.quests.get(g.str("quest").toLowerCase(Locale.ROOT));
				if (state == null)
				{
					return null;
				}
				switch (state)
				{
					case "FINISHED":
						return new Result(1, "Completed", "", true);
					case "IN_PROGRESS":
						return new Result(0.5, "In progress", "Click for the wiki guide", false);
					default:
						return new Result(0, "Not started", "Click for the wiki guide", false);
				}
			}
			case "item_owned":
			{
				String item = g.str("item").toLowerCase(Locale.ROOT);
				double target = Math.max(1, g.num("qty", g.target > 0 ? g.target : 1));
				long carried = f.carried.getOrDefault(item, 0L);
				double have = f.bankSeen ? f.bank.getOrDefault(item, 0L) + carried : Math.max(carried, g.current);
				if (!f.bankSeen && carried == 0)
				{
					return null;
				}
				String hint = f.bankSeen ? toGo(target - have, " more needed") : "Open your bank to count it";
				return new Result(ratio(have, target), fmt(have) + " / " + fmt(target), hint, have >= target);
			}
			default:
				return null;
		}
	}

	private static Result fromServer(Goal g)
	{
		boolean counted = g.target > 0 && g.current >= 0;
		String detail = counted ? fmt(g.current) + " / " + fmt(g.target) : g.done ? "Done" : "";
		double p = g.done ? 1 : g.progress >= 0 ? Math.min(1, g.progress) : counted ? ratio(g.current, g.target) : -1;
		String hint = !g.info.isEmpty() ? g.info
			: "clog_item".equals(g.type) ? "Not in your collection log yet"
			: "item_owned".equals(g.type) ? "Open your bank to count it"
			: "Updates when Nib Tracker sees it";
		return new Result(p, detail, hint, g.done);
	}

	private static String toGo(double left, String what)
	{
		return left > 0 ? fmt(Math.ceil(left)) + what : "";
	}

	/** 13,034,431 as 13.0M and 250,000 as 250K, to keep the panel's value column narrow. */
	static String compact(double n)
	{
		if (n >= 10_000_000)
		{
			return String.format(Locale.US, "%.1fM", n / 1_000_000);
		}
		if (n >= 100_000)
		{
			return Math.round(n / 1000) + "K";
		}
		return fmt(n);
	}

	/** A boss name as a Wise Old Man metric key, as the server's bt_wom_metric does, with its alias list. */
	static String metric(String name, Map<String, String> aliases)
	{
		String k = name.toLowerCase(Locale.ROOT).replace("'", "").replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
		return aliases.getOrDefault(k, k);
	}

	/** Skill names as the web app writes them, as RuneLite's lower-case names. */
	static String skillKey(String skill)
	{
		String s = skill.toLowerCase(Locale.ROOT);
		return "runecrafting".equals(s) ? "runecraft" : s;
	}

	static int xpFor(int level)
	{
		return Experience.getXpForLevel(Math.max(1, Math.min(Experience.MAX_VIRT_LEVEL, level)));
	}

	private static double ratio(double have, double need)
	{
		return need <= 0 ? 1 : Math.max(0, Math.min(1, have / need));
	}

	static String fmt(double n)
	{
		return NumberFormat.getIntegerInstance(Locale.US).format((long) n);
	}

	private static String text(JsonObject o, String key)
	{
		JsonElement v = o.get(key);
		return v != null && v.isJsonPrimitive() ? v.getAsString() : "";
	}

	private static double number(JsonObject o, String key, double fallback)
	{
		JsonElement v = o.get(key);
		return v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber() ? v.getAsDouble() : fallback;
	}

	private static double number(JsonArray a, int i)
	{
		JsonElement v = a.get(i);
		return v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber() ? v.getAsDouble() : 0;
	}

	/** A goal's value in a few characters, for the game screen: "73/80", "34 left", or a percentage when it's longer. */
	static String shortText(String detail, double progress, boolean done)
	{
		if (done)
		{
			return "Done";
		}
		String d = detail == null ? "" : detail.replace(" / ", "/").trim();
		if (d.length() <= 12)
		{
			return d.isEmpty() && progress >= 0 ? Math.round(progress * 100) + "%" : d;
		}
		return progress >= 0 ? Math.round(progress * 100) + "%" : d.substring(0, 10) + "..";
	}
}
