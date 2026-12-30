package com.nibtracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import net.runelite.api.coords.WorldPoint;

/**
 * The way to a place the player sent from the website, as steps to read: the teleport, then what the website says to do
 * from where it lands. Of the website's teleports it names the first one the player carries, as a map plugin would use, or
 * all of them when none is carried.
 */
@RequiredArgsConstructor
class RouteSteps
{
	/** One teleport the website knows: what it's called, where it lands, and what to do from there. */
	@RequiredArgsConstructor
	static final class Way
	{
		final String name;
		final WorldPoint land;
		final List<String> steps;
		/* What those steps say to click, where the website knows. */
		List<RouteClick> clicks = Collections.emptyList();
		/* Whether it lands past the way in. */
		boolean inside;

		/** Whether someone here has just used it, or near enough. */
		boolean landed(WorldPoint me)
		{
			return me.distanceTo(land) <= LANDED;
		}

		/** What to do, to read: only a teleport is called one. */
		String say()
		{
			return name.startsWith("Take ") ? name : "Teleport: " + name;
		}
	}

	/** How far along the player is: on the way, at the way in, or through it. */
	enum Stage
	{
		WALK, WAY_IN, INSIDE
	}

	/** A line of the box: done ones are dimmed, and the one to do now stands out. */
	@EqualsAndHashCode
	@RequiredArgsConstructor
	static final class Line
	{
		final String text;
		final boolean done;
		final boolean now;

		@Override
		public String toString()
		{
			return (done ? "[x] " : now ? "> " : "") + text;
		}
	}

	/* Tiles from where a teleport lands that still count as having used it. */
	private static final int LANDED = 20;
	/* Further than this isn't a walk: another part of the map, or underground. */
	private static final int FAR = 500;
	/* Close enough to something to be using it. */
	private static final int BY = 5;
	/* Further in a tick than anyone runs, so a teleport, a door, a boat or a cave took them. */
	private static final int STEP = 4;

	private static final List<String> RING_STAFFS = Arrays.asList("dramen staff", "lunar staff");

	final String name;
	private final WorldPoint to;
	private final List<Way> ways;
	/* What to click once there. */
	private final List<RouteClick> clicks;
	/* What to do when the website has no steps for the place. */
	private final String unknown;
	/* A farm run's stop: the website picked its one teleport, so it's named whether or not RuneLite sees it carried, and unnumbered. */
	boolean picked;
	/* The teleport to use now, or null once one has been used. */
	Way use;
	private Way landed;
	/* Which of that way's things to click is next, and whether the player has stood by it. */
	private int next;
	private boolean by;
	private WorldPoint last;

	static boolean jumped(WorldPoint was, WorldPoint me)
	{
		return was != null && me.distanceTo(was) > STEP;
	}

	/** The steps for a player standing at {@code me} with these items on them. Called once a tick, to follow them along the way. */
	List<Line> lines(WorldPoint me, Collection<String> carried, Stage stage)
	{
		boolean walk = stage == Stage.WALK;
		if (walk && me != null)
		{
			follow(me, carried);
		}
		List<RouteClick> clicks = this.clicks;
		List<String> before = new ArrayList<>();
		Way way = landed != null ? landed : carriedOf(carried);
		use = walk && landed == null ? way : null;
		if (way != null)
		{
			before.add(way.say());
			before.addAll(way.steps);
			clicks = way.inside ? Collections.emptyList() : clicks;
		}
		else if (walk && !ways.isEmpty())
		{
			List<Line> out = new ArrayList<>();
			out.add(new Line("Teleport with one of these:", false, true));
			ways.forEach(w -> out.add(new Line("- " + w.name, false, false)));
			return out;
		}
		else if (walk || clicks.isEmpty())
		{
			before.add(unknown);
		}
		List<String> all = new ArrayList<>(before);
		clicks.forEach(c -> all.add(c.say));
		int now = walk ? landed == null ? 0 : 1 + stepsDone(landed)
			: clicks.isEmpty() ? before.size() - 1 : before.size() + Math.min(stage == Stage.INSIDE ? 1 : 0, clicks.size() - 1);
		now = Math.min(now, all.size() - 1);
		List<Line> out = new ArrayList<>();
		for (int i = 0; i < all.size(); i++)
		{
			out.add(new Line((all.size() > 1 && !picked ? i + 1 + ". " : "") + all.get(i), i < now, i == now));
		}
		return out;
	}

	private Way carriedOf(Collection<String> carried)
	{
		return ways.stream().filter(w -> picked || carries(w.name, carried)).findFirst().orElse(null);
	}

	/** Notes which teleport the player used and how far along its way they are. */
	private void follow(WorldPoint me, Collection<String> carried)
	{
		WorldPoint was = last;
		last = me;
		boolean jumped = jumped(was, me);
		Way here = ways.stream().filter(w -> w.landed(me)).findFirst().orElse(null);
		boolean used = jumped && landed != null && next < landed.clicks.size() && was.distanceTo(landed.clicks.get(next).at) <= BY;
		/* Another teleport, or one that takes them away again, starts the steps over. */
		if (landed != null && jumped && !used && (here != null || me.distanceTo2D(to) > was.distanceTo2D(to)))
		{
			landed = null;
		}
		if (landed == null)
		{
			Way way = carriedOf(carried);
			int walk = way == null || way.inside ? FAR : way.land.distanceTo(to);
			boolean nearer = walk < FAR && me.distanceTo(to) <= walk;
			landed = here != null ? here : nearer ? way : null;
			next = 0;
			by = false;
			used = false;
		}
		if (landed == null)
		{
			return;
		}
		List<RouteClick> clicks = landed.clicks;
		for (int i = clicks.size() - 1; i > next; i--)
		{
			if (me.distanceTo(clicks.get(i).at) <= 1)
			{
				next = i;
				used = false;
			}
		}
		if (next < clicks.size())
		{
			WorldPoint at = clicks.get(next).at, then = next + 1 < clicks.size() ? clicks.get(next + 1).at : to;
			by |= me.distanceTo(at) <= BY;
			int gap = at.distanceTo2D(then);
			if (used || by && gap < FAR && me.distanceTo(then) <= gap - Math.min(2, gap))
			{
				next++;
				by = false;
			}
		}
	}

	/** How many of a way's steps are behind the player: one each for what there is to click, or one for the same thing several times. */
	private int stepsDone(Way way)
	{
		int step = 0;
		for (int i = 1; i <= next; i++)
		{
			boolean again = i < way.clicks.size() && way.clicks.get(i).name.equals(way.clicks.get(i - 1).name) && way.clicks.get(i).option.equals(way.clicks.get(i - 1).option);
			boolean written = step + 1 < way.steps.size() && way.steps.get(step + 1).equals(way.steps.get(step));
			step += again && !written ? 0 : 1;
		}
		return step;
	}

	/** How far there is to go, as the crow flies. */
	String left(WorldPoint me)
	{
		int tiles = me == null ? Integer.MAX_VALUE : me.distanceTo2D(to);
		return tiles > FAR ? "Far away" : tiles == 1 ? "1 tile" : tiles + " tiles";
	}

	/** The last thing to do at the place itself, or null when the website has no steps. */
	String last()
	{
		List<String> all = ways.isEmpty() ? Collections.emptyList() : (landed != null ? landed : ways.get(0)).steps;
		return all.isEmpty() ? null : all.get(all.size() - 1);
	}

	/**
	 * Whether one of these items is the teleport's: "Games necklace(8)" for "Games necklace: Corporeal Beast", or a staff that
	 * opens fairy rings for "Fairy ring BIQ".
	 */
	static boolean carries(String way, Collection<String> items)
	{
		String item = plain(way.split(":")[0]);
		return items.stream().map(RouteSteps::plain).anyMatch(i -> i.equals(item) || i.equals(item.replaceFirst(" tablet$", " teleport"))
			|| item.equals("quetzal") && i.endsWith("quetzal whistle") || item.startsWith("fairy ring") && RING_STAFFS.contains(i));
	}

	/* Without charges, doses and notes in brackets. */
	static String plain(String name)
	{
		return name.toLowerCase(Locale.ROOT).replaceAll("\\s*\\(.*$", "").replaceAll("\\s+\\d+$", "").trim();
	}
}
