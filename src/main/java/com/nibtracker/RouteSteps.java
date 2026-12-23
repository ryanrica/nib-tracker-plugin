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

		Way(String name, WorldPoint land, List<String> steps)
		{
			this.name = name;
			this.land = land;
			this.steps = Collections.unmodifiableList(steps);
		}
	}

	/** A line of the box: done ones are dimmed. */
	static final class Line
	{
		final String text;
		final boolean done;

		Line(String text, boolean done)
		{
			this.text = text;
			this.done = done;
		}

		@Override
		public String toString()
		{
			return (done ? "[x] " : "") + text;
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
	private final String follow;
	private Way landed;

	/** {@code follow} is what to do when the website has no steps for the place. */
	RouteSteps(String name, WorldPoint to, List<Way> ways, String follow)
	{
		this.name = name;
		this.to = to;
		this.ways = ways;
		this.follow = follow;
	}

	/** The steps for a player standing at {@code me} with these items on them. */
	List<Line> lines(WorldPoint me, Collection<String> carried)
	{
		if (ways.isEmpty())
		{
			return Collections.singletonList(new Line(follow, false));
		}
		if (landed == null && me != null)
		{
			landed = ways.stream().filter(w -> me.distanceTo(w.land) <= LANDED).findFirst().orElse(null);
		}
		List<Line> out = new ArrayList<>();
		Way way = landed != null ? landed : ways.stream().filter(w -> carries(w.name, carried)).findFirst().orElse(null);
		if (way == null)
		{
			out.add(new Line("Teleport with one of these:", false));
			ways.forEach(w -> out.add(new Line("- " + w.name, false)));
			return out;
		}
		out.add(new Line("1. Teleport: " + way.name, landed != null));
		for (int i = 0; i < way.steps.size(); i++)
		{
			out.add(new Line((i + 2) + ". " + way.steps.get(i), false));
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
