package com.nibtracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import net.runelite.api.coords.WorldPoint;

/**
 * The way to a place the player sent from the website, as steps to read: the teleport, then what the website says to do
 * from where it lands. Of the website's teleports it names the first one the player carries, as a map plugin would use, or
 * all of them when none is carried.
 */
class RouteSteps
{
	/** One teleport the website knows: what it's called, where it lands, and what to do from there. */
	static final class Way
	{
		final String name;
		final WorldPoint land;
		final List<String> steps;
		/* What those steps say to click, where the website knows. */
		List<RouteClick> clicks = Collections.emptyList();
		/* Whether it lands past the way in. */
		boolean inside;

		Way(String name, WorldPoint land, List<String> steps)
		{
			this.name = name;
			this.land = land;
			this.steps = Collections.unmodifiableList(steps);
		}
	}

	/** How far along the player is: on the way, at the way in, or through it. */
	enum Stage
	{
		WALK, WAY_IN, INSIDE
	}

	/** A line of the box: done ones are dimmed, and the one to do now stands out. */
	static final class Line
	{
		final String text;
		final boolean done;
		final boolean now;

		Line(String text, boolean done, boolean now)
		{
			this.text = text;
			this.done = done;
			this.now = now;
		}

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

	private static final List<String> RING_STAFFS = Arrays.asList("dramen staff", "lunar staff");

	final String name;
	private final WorldPoint to;
	private final List<Way> ways;
	private final List<RouteClick> clicks;
	private final String follow;
	private Way landed;

	/** {@code clicks} is what to click once there, and {@code follow} what to do when the website has no steps for the place. */
	RouteSteps(String name, WorldPoint to, List<Way> ways, List<RouteClick> clicks, String follow)
	{
		this.clicks = clicks;
		this.name = name;
		this.to = to;
		this.ways = ways;
		this.follow = follow;
	}

	/** The steps for a player standing at {@code me} with these items on them. */
	List<Line> lines(WorldPoint me, Collection<String> carried, Stage stage)
	{
		boolean walk = stage == Stage.WALK;
		if (landed == null && me != null && walk)
		{
			landed = ways.stream().filter(w -> me.distanceTo(w.land) <= LANDED).findFirst().orElse(null);
		}
		List<RouteClick> clicks = this.clicks;
		List<String> before = new ArrayList<>();
		Way way = landed != null ? landed : ways.stream().filter(w -> carries(w.name, carried)).findFirst().orElse(null);
		if (way != null)
		{
			before.add("Teleport: " + way.name);
			before.addAll(way.steps);
			clicks = way.inside ? Collections.emptyList() : clicks;
		}
		else if (walk && !ways.isEmpty())
		{
			List<Line> out = new ArrayList<>();
			out.add(new Line("Teleport with one of these:", false, false));
			ways.forEach(w -> out.add(new Line("- " + w.name, false, false)));
			return out;
		}
		else if (walk || clicks.isEmpty())
		{
			before.add(follow);
		}
		int now = walk ? -1 : clicks.isEmpty() ? before.size() - 1 : before.size() + Math.min(stage == Stage.INSIDE ? 1 : 0, clicks.size() - 1);
		List<String> all = new ArrayList<>(before);
		clicks.forEach(c -> all.add(c.say));
		List<Line> out = new ArrayList<>();
		for (int i = 0; i < all.size(); i++)
		{
			out.add(new Line((all.size() > 1 ? i + 1 + ". " : "") + all.get(i), walk ? i == 0 && landed != null : i < now, i == now && way != null || i == now && !clicks.isEmpty()));
		}
		return out;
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
		return items.stream().map(RouteSteps::plain).anyMatch(i -> i.equals(item) || (item.startsWith("fairy ring") && RING_STAFFS.contains(i)));
	}

	/* Without charges, doses and notes in brackets. */
	private static String plain(String name)
	{
		return name.toLowerCase(Locale.ROOT).replaceAll("\\s*\\(.*$", "").replaceAll("\\s+\\d+$", "").trim();
	}
}
