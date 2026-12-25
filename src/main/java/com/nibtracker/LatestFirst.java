package com.nibtracker;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The order of "Working on": the goal you last got further with comes first. One kill moves several XP goals at once, so XP
 * counts as a little older than a kill, an item or a quest step, and Hitpoints XP as older again: every style trains it.
 * Kept free of the client so it can be unit tested.
 */
final class LatestFirst
{
	/** What a goal is measured by, and how many seconds older that makes it count. */
	enum Kind
	{
		STEP(0), XP(600), HITPOINTS(660);

		private final int older;

		Kind(int older)
		{
			this.older = older;
		}
	}

	private static final int KEPT = 40;
	/* XP moves a goal every few seconds, and a saved setting is written to disk. */
	private static final long SAVE_EVERY = 300;

	/* When each main goal last moved (epoch seconds), and how far each goal and part was when last looked at. */
	private final Map<String, Long> moved = new HashMap<>();
	private final Map<String, String> seen = new HashMap<>();
	private List<String> savedOrder = new ArrayList<>();
	private long savedAt;
	private boolean changed;

	/** Starts again from what {@link #save} gave for this character. */
	void load(String saved)
	{
		moved.clear();
		seen.clear();
		savedAt = 0;
		changed = false;
		for (String line : saved == null ? new String[0] : saved.split("\n"))
		{
			int tab = line.indexOf('\t');
			if (tab > 0 && line.substring(tab + 1).matches("\\d{1,12}"))
			{
				moved.put(line.substring(0, tab), Long.parseLong(line.substring(tab + 1)));
			}
		}
		savedOrder = order();
	}

	/**
	 * How far a goal is now. {@code main} is the goal it's part of (or itself), which is what moves up. The first look at a
	 * goal counts for nothing, and neither does a {@code quiet} one: the website or the bank filling in what was so already.
	 */
	void look(String id, String main, String measure, Kind kind, boolean quiet, long now)
	{
		String before = seen.put(id, measure);
		if (before != null && !before.equals(measure) && !quiet)
		{
			moved.merge(main, now - kind.older, Math::max);
			changed = true;
		}
	}

	/** What to save, or null while there's nothing worth writing: a new order straight away, a new time every few minutes. */
	String save(long now)
	{
		List<String> order = order();
		if (!changed || order.equals(savedOrder) && now - savedAt < SAVE_EVERY)
		{
			return null;
		}
		savedOrder = order;
		savedAt = now;
		changed = false;
		StringBuilder out = new StringBuilder();
		order.stream().limit(KEPT).forEach(id -> out.append(out.length() == 0 ? "" : "\n").append(id).append('\t').append(moved.get(id)));
		return out.toString();
	}

	private List<String> order()
	{
		List<String> out = new ArrayList<>(moved.keySet());
		out.sort(Comparator.comparing((String id) -> -moved.get(id)).thenComparing(id -> id));
		return out;
	}

	/** These goals, the latest to move first; behind them the ones that never did: the Slayer task, starred ones, then the furthest along. */
	void sort(List<GoalLayout.Group> goals, Set<String> starred)
	{
		goals.sort(Comparator.comparing((GoalLayout.Group g) -> -moved.getOrDefault(g.main.id, 0L))
			.thenComparing(g -> !GoalTracker.SLAYER_TASK.equals(g.main.id))
			.thenComparing(g -> !starred.contains(g.main.id))
			.thenComparing(g -> -g.progress()));
	}
}
