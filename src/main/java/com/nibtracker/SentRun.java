package com.nibtracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import net.runelite.api.coords.WorldPoint;

/**
 * A farm run the player sent from the website: its stops in order, which one they're on, and what is left to do there. A stop
 * is done when none of its patches is left to pick, clear or plant, or when the player goes on by teleport after doing
 * something there: nobody has to click through it. Stops can be done in any order: one done out of turn counts, and the run
 * goes back to the first still to do. Pure, so it can be tested.
 */
class SentRun
{
	/** One stop: where it is, the teleport there (null on foot), what to do, and its patches as {region, kind}, then the names of those meant when it's not all of them. */
	@RequiredArgsConstructor
	static final class Stop
	{
		final String name;
		final WorldPoint place;
		final RouteSteps.Way way;
		/* The first ones say what to do with each patch, in the patches' order; any after those are notes. */
		final List<String> jobs;
		final List<String[]> patches;
		/* Which part of the run it's on, such as "Tree run" after a herb run; null when the run is all one. */
		final String part;
	}

	/* Tiles from a stop's first patch that count as being there. */
	private static final int HERE = 10;
	/* How far a teleport has to take them to have left: bird houses are done with one between them. */
	private static final int AWAY = 150;
	/* Ticks: how long to have been there for leaving to count, how long a finished stop stays, and longer when there is a
	   gardener to pay. */
	private static final int STAYED = 5, SETTLE = 3, PAYING = 25;
	private static final int BIRD_HOUSES = 4;
	/* Where a patch's names start, after its region and kind. */
	private static final int NAMED = 2;
	/* What became of a stop. LATER was left as it was in its turn, so it comes once more after the others; SKIPPED isn't
	   coming again. OUT was never on it: everything there was growing when the run started. */
	private static final char TO_DO = '0', DONE = '1', SKIPPED = '2', LATER = '3', OUT = '4';

	final String id;
	final String name;
	final List<Stop> stops;
	private final char[] state;
	private int at;
	/* Ticks since the player got to this stop, 0 before that. */
	private int here;
	/* Whether something was left to do since this became the stop. */
	private boolean open;
	private int settled;
	private boolean[] planted;
	/* What the patches here looked like once the player was there, null before that. */
	private String found;
	private boolean worked;
	/* What to say of a part that has just been finished, null when nothing is. */
	private String partDone;

	SentRun(String id, String name, List<Stop> stops)
	{
		this.id = id;
		this.name = name;
		this.stops = stops;
		state = new char[stops.size()];
		Arrays.fill(state, TO_DO);
		go(0);
	}

	/** Carries on where it was, from what {@link #saved} gave. False for another run's, which is ignored. */
	boolean resume(String saved)
	{
		if (saved == null || !saved.startsWith(id + ":") || saved.length() != id.length() + 1 + state.length)
		{
			return false;
		}
		saved.getChars(id.length() + 1, saved.length(), state, 0);
		go(next(-1));
		partDone = null;
		return true;
	}

	/** Leaves out the stops where everything is still growing. */
	void trim(List<Routines.Patch> farm, long now)
	{
		for (int i = 0; i < state.length; i++)
		{
			state[i] = stops.get(i).patches.stream().allMatch(p -> planted(p, farm, now)) ? OUT : state[i];
		}
		go(next(-1));
		partDone = null;
	}

	/** What became of each stop, to keep over a restart: the website hands a run out again for half an hour. */
	String saved()
	{
		return id + ':' + new String(state);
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
			leave(worked ? DONE : SKIPPED);
		}
	}

	private void leave(char as)
	{
		state[at] = as;
		go(next(-1));
	}

	/* What leaving this stop without planting it all makes of it: done if anything was, or if Time Tracking can't tell. Left as
	   it was, it keeps its turn if that hasn't come, and otherwise comes once more. */
	private char left()
	{
		if (here <= STAYED)
		{
			return state[at];
		}
		if (worked || found == null || found.isEmpty())
		{
			return DONE;
		}
		return at != next(-1) ? state[at] : state[at] == LATER ? SKIPPED : LATER;
	}

	/** Ends it. */
	void end()
	{
		Arrays.fill(state, DONE);
		go(-1);
	}

	private void go(int to)
	{
		String part = at < 0 || to < 0 ? null : stops.get(at).part, next = to < 0 ? null : stops.get(to).part;
		if (part != null && next != null && !part.equals(next) && on(part).allMatch(this::over))
		{
			partDone = part + " done. Next: " + next + ", " + stops.get(to).name + ".";
		}
		at = to;
		here = 0;
		settled = 0;
		open = false;
		found = null;
		worked = false;
		planted = new boolean[to < 0 ? 0 : stops.get(to).patches.size()];
	}

	/* The first stop still to do other than this one, those left for later last; -1 when there is none. */
	private int next(int but)
	{
		int later = -1;
		for (int i = 0; i < state.length; i++)
		{
			if (i != but && state[i] == TO_DO)
			{
				return i;
			}
			if (i != but && state[i] == LATER && later < 0)
			{
				later = i;
			}
		}
		return later;
	}

	private boolean over(int stop)
	{
		return state[stop] != TO_DO && state[stop] != LATER;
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
			state[at] = here > 0 ? left() : state[at];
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
		if (here > SETTLE)
		{
			String looks = looks(s, farm, now);
			found = found == null ? looks : found;
			worked |= !looks.equals(found);
		}
		open |= !all;
		settled = all && (open || here > 0) ? settled + 1 : 0;
		if (settled > (open && pays(s) ? PAYING : SETTLE))
		{
			leave(DONE);
		}
		else if (here > 0 && away(me, was))
		{
			leave(left());
		}
	}

	/* The stop still to do that the player stands at, this one first; -1 for none. */
	private int by(WorldPoint me)
	{
		if (me.distanceTo(stop().place) <= HERE)
		{
			return at;
		}
		for (int i = 0; i < state.length; i++)
		{
			if (!over(i) && me.distanceTo(stops.get(i).place) <= HERE)
			{
				return i;
			}
		}
		return -1;
	}

	private boolean away(WorldPoint me, WorldPoint was)
	{
		int n = next(at);
		RouteSteps.Way way = n < 0 ? null : stops.get(n).way;
		return RouteSteps.jumped(was, me) && (me.distanceTo2D(stop().place) > AWAY || way != null && way.landed(me));
	}

	/* What RuneLite knows of a stop's patches that changes when the player does something with them, and not by growing. */
	private static String looks(Stop s, List<Routines.Patch> farm, long now)
	{
		StringBuilder out = new StringBuilder();
		for (Routines.Patch p : farm)
		{
			if (s.patches.stream().anyMatch(q -> of(q, p)))
			{
				boolean ready = "ready".equals(p.state) || p.readyAt(now);
				out.append(p.name).append(ready ? "ready" + p.progress : p.state).append(p.itemId).append(p.crop).append(';');
			}
		}
		return out.toString();
	}

	/** Whether a patch is {@code patch}, a {region, kind} or one with names. */
	static boolean of(String[] patch, Routines.Patch p)
	{
		return patch[0].equals(p.region) && kind(patch[1]).equals(kind(p.kind)) && (patch.length == NAMED || Arrays.asList(patch).lastIndexOf(p.name) >= NAMED);
	}

	/** Whether nothing is left to do with these patches: all of them are growing. One RuneLite hasn't seen may need planting. */
	private static boolean planted(String[] patch, List<Routines.Patch> farm, long now)
	{
		boolean houses = "birdhouse".equals(patch[1]);
		int growing = 0;
		for (Routines.Patch p : farm)
		{
			if (!of(patch, p))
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
		return growing >= (patch.length > NAMED ? patch.length - NAMED : houses ? BIRD_HOUSES : 1);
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

	/** How far the run is, as "2 of 6 done". */
	String count()
	{
		return done(null) + " of " + on(null).count() + " done";
	}

	/** How far the part of the run this stop is on is, or the run itself when it's all one. */
	RouteProgress progress(List<RouteSteps.Line> lines)
	{
		String part = stop().part;
		return new RouteProgress(part == null ? name : part, stop().name, RouteProgress.step(lines), done(part), (int) on(part).count());
	}

	private int done(String part)
	{
		return (int) on(part).filter(i -> state[i] == DONE).count();
	}

	/* The stops on a part of the run, or all of them for null. */
	private IntStream on(String part)
	{
		return IntStream.range(0, state.length).filter(i -> state[i] != OUT && (part == null || part.equals(stops.get(i).part)));
	}

	/** "Herb run done. Next: Tree run, Lumbridge.", once when a part of the run is finished; null the rest of the time. */
	String partDone()
	{
		String said = partDone;
		partDone = null;
		return said;
	}

	/** What comes after this stop. */
	String after()
	{
		int n = next(at);
		if (n < 0)
		{
			return "Last stop";
		}
		Stop s = stops.get(n);
		return "Next: " + (s.part == null || s.part.equals(stop().part) ? "" : s.part + ", ") + s.name;
	}
}
