package com.nibtracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.runelite.api.coords.WorldPoint;

/**
 * A farm run the player sent from the website: its stops in order, which one they're on, and what is left to do there. A stop
 * is over when none of its patches is left to pick, clear or plant, or when the player goes on by teleport after having been
 * there: nobody has to click through it. Stops can be done in any order. Pure, so it can be tested.
 */
class SentRun
{
	/** One stop: where it is, the teleport there (null on foot), what to do, and its patches as {region, kind}. */
	static final class Stop
	{
		final String name;
		final WorldPoint place;
		final RouteSteps.Way way;
		/* The first ones say what to do with each patch, in the patches' order; any after those are notes. */
		final List<String> jobs;
		final List<String[]> patches;

		Stop(String name, WorldPoint place, RouteSteps.Way way, List<String> jobs, List<String[]> patches)
		{
			this.name = name;
			this.place = place;
			this.way = way;
			this.jobs = Collections.unmodifiableList(jobs);
			this.patches = Collections.unmodifiableList(patches);
		}
	}

	/* Tiles from a stop's first patch that count as being there. */
	private static final int HERE = 10;
	/* Further in a tick than anyone runs, and how far that has to take them to have left: bird houses are done with a
	   teleport between them. */
	private static final int STEP = 4, AWAY = 150;
	/* Tiles from where the next stop's teleport lands that count as having used it. */
	private static final int LANDED = 20;
	/* Ticks: how long to have been there for leaving to count, how long a finished stop stays, and longer when there is a
	   gardener to pay. */
	private static final int STAYED = 5, SETTLE = 3, PAYING = 25;
	private static final int BIRD_HOUSES = 4;

	final String id;
	final String name;
	final List<Stop> stops;
	private final boolean[] done;
	private int at;
	/* Ticks since the player got to this stop, 0 before that. */
	private int here;
	/* Whether something was left to do since this became the stop. */
	private boolean open;
	private int settled;
	private boolean[] planted;

	SentRun(String id, String name, List<Stop> stops)
	{
		this.id = id;
		this.name = name;
		this.stops = Collections.unmodifiableList(stops);
		done = new boolean[stops.size()];
		go(0);
	}

	/** Carries on where it was, from what {@link #saved} gave; another run's is ignored. */
	void resume(String saved)
	{
		if (saved == null || !saved.startsWith(id + ":") || saved.length() != id.length() + 1 + done.length)
		{
			return;
		}
		for (int i = 0; i < done.length; i++)
		{
			done[i] = saved.charAt(id.length() + 1 + i) == '1';
		}
		go(next(-1));
	}

	/** Which stops are done, to keep over a restart: the website hands a run out again for half an hour. */
	String saved()
	{
		StringBuilder s = new StringBuilder(id).append(':');
		for (boolean d : done)
		{
			s.append(d ? '1' : '0');
		}
		return s.toString();
	}

	/** The stop they're on, counted from 0, or -1 when the run is over. */
	int at()
	{
		return at;
	}

	boolean over()
	{
		return at < 0;
	}

	Stop stop()
	{
		return stops.get(at);
	}

	boolean there()
	{
		return here > 0;
	}

	/** Goes on to the next stop, whatever is left here. */
	void skip()
	{
		if (!over())
		{
			done[at] = true;
			go(next(at));
		}
	}

	/** Ends it. */
	void end()
	{
		Arrays.fill(done, true);
		go(-1);
	}

	private void go(int to)
	{
		at = to;
		here = 0;
		settled = 0;
		open = false;
		planted = new boolean[to < 0 ? 0 : stops.get(to).patches.size()];
	}

	/* The first stop not done after this one, or from the start; -1 when there is none. */
	private int next(int from)
	{
		for (int i = 1; i <= done.length; i++)
		{
			int k = Math.floorMod(from + i, done.length);
			if (!done[k])
			{
				return k;
			}
		}
		return -1;
	}

	/** Once a tick: where the player is, where they were a tick ago (either may be null), and every patch RuneLite knows. */
	void tick(WorldPoint me, WorldPoint was, List<Routines.Patch> farm, long now)
	{
		if (over() || me == null)
		{
			return;
		}
		int by = by(me);
		if (by >= 0 && by != at)
		{
			if (here >= STAYED)
			{
				done[at] = true;
			}
			go(by);
		}
		if (here > 0 || by == at)
		{
			here++;
		}
		Stop s = stop();
		boolean all = !s.patches.isEmpty();
		for (int i = 0; i < planted.length; i++)
		{
			planted[i] = planted(s.patches.get(i), farm, now);
			all &= planted[i];
		}
		open |= !all;
		settled = all && (open || here > 0) ? settled + 1 : 0;
		if (settled > (open && pays(s) ? PAYING : SETTLE) || here > STAYED && left(me, was))
		{
			skip();
		}
	}

	/* The stop still to do that the player stands at, this one first; -1 for none. */
	private int by(WorldPoint me)
	{
		if (me.distanceTo(stop().place) <= HERE)
		{
			return at;
		}
		for (int i = 0; i < done.length; i++)
		{
			if (!done[i] && me.distanceTo(stops.get(i).place) <= HERE)
			{
				return i;
			}
		}
		return -1;
	}

	private boolean left(WorldPoint me, WorldPoint was)
	{
		if (was == null || me.distanceTo(was) <= STEP)
		{
			return false;
		}
		int n = next(at);
		RouteSteps.Way way = n < 0 || n == at ? null : stops.get(n).way;
		return me.distanceTo2D(stop().place) > AWAY || way != null && me.distanceTo(way.land) <= LANDED;
	}

	/** Whether nothing is left to do with these patches: all of them are growing. One RuneLite hasn't seen may need planting. */
	private static boolean planted(String[] patch, List<Routines.Patch> farm, long now)
	{
		boolean houses = "birdhouse".equals(patch[1]);
		int growing = 0;
		for (Routines.Patch p : farm)
		{
			if (!patch[0].equals(p.region) || !kind(patch[1]).equals(kind(p.kind)))
			{
				continue;
			}
			boolean grows = "growing".equals(p.state) && !p.readyAt(now);
			if (!grows && !houses)
			{
				return false;
			}
			growing += grows ? 1 : 0;
		}
		return growing >= (houses ? BIRD_HOUSES : 1);
	}

	/* Time Tracking lists coral with the seaweed. */
	private static String kind(String k)
	{
		return "coral".equals(k) ? "seaweed" : k;
	}

	private static boolean pays(Stop s)
	{
		return s.jobs.stream().anyMatch(j -> j.contains("Pay "));
	}

	/** The box's lines for this stop: {@code way} is how to get there, left out once they are. */
	List<RouteSteps.Line> lines(List<RouteSteps.Line> way)
	{
		List<RouteSteps.Line> out = new ArrayList<>(there() ? Collections.emptyList() : way);
		Stop s = stop();
		boolean now = there();
		for (int i = 0; i < s.jobs.size(); i++)
		{
			boolean ticked = i < planted.length && planted[i], next = now && !ticked && i < Math.max(1, planted.length);
			out.add(new RouteSteps.Line(s.jobs.get(i), ticked, next));
			now &= !next;
		}
		if (now && settled > 0 && open && pays(s))
		{
			out.add(new RouteSteps.Line("Pay the gardener before you go", false, true));
		}
		return out;
	}

	/** Which stop this is, as "2 of 6". */
	String count()
	{
		return at + 1 + " of " + stops.size();
	}

	/** What comes after this stop. */
	String after()
	{
		int n = next(at);
		return n < 0 || n == at ? "Last stop" : "Next: " + stops.get(n).name;
	}
}
