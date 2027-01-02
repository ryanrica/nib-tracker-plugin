package com.nibtracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import net.runelite.api.coords.WorldPoint;

/**
 * A farm run the player sent from the website: its stops in order, which one they're on, and what is left to do there. A stop
 * is done when none of its patches is left to pick, clear or plant: nobody has to click through it. It follows the player: a
 * stop they're near is the one to do, whichever was next, and one they leave unfinished comes round again until it's done or
 * they press Next stop. Pure, so it can be tested.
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

	/** A stop as the panel lists it, with the teleport there and what to do. */
	@EqualsAndHashCode
	@RequiredArgsConstructor
	static final class Row
	{
		final String name;
		final String part;
		final boolean now;
		final boolean done;
		final boolean skipped;
		final String todo;
	}

	/* Tiles from a stop's first patch that count as being there, and as being close enough to do it before any other. */
	private static final int HERE = 10, NEAR = 64;
	/* How far a teleport has to take them to have left. */
	private static final int AWAY = 150;
	/* Ticks: how long to have been there for leaving to count, how long a finished stop stays, and longer when there is a
	   gardener to pay. */
	private static final int STAYED = 5, SETTLE = 3, PAYING = 25;
	/* The four bird houses, which the website sends as one stop: two side by side in the valley, and two far apart in the meadow. */
	private static final String HOUSES = "birdhouse", ISLAND = "Fossil Island", VALLEY = "Verdant Valley", MEADOW = "Mushroom Meadow";
	private static final WorldPoint BY_VALLEY = new WorldPoint(3765, 3757, 0), BY_NORTH = new WorldPoint(3677, 3882, 0), BY_SOUTH = new WorldPoint(3679, 3815, 0);
	private static final int BIRD_HOUSES = 4;
	/* By the Farming Guild's west wall: https://oldschool.runescape.wiki/w/Seed_vault */
	static final WorldPoint VAULT = new WorldPoint(1247, 3740, 0);
	/* These grow back after picking, so nothing has to be planted. */
	private static final List<String> REGROW = Arrays.asList("bush", "cactus", "fruit_tree");
	/* Where a patch's names start, after its region and kind. */
	private static final int NAMED = 2;
	/* What became of a stop. LATER was left unfinished in its turn, so it comes again after the others; SKIPPED isn't coming
	   again. OUT was never on it: everything there was growing when the run started. */
	private static final char TO_DO = '0', DONE = '1', SKIPPED = '2', LATER = '3', OUT = '4';

	final String id;
	final String name;
	final List<Stop> stops;
	private final char[] state;
	/* The teleport to each stop from afar: its own, or for one that's reached on foot from another stop, that one's. */
	private final RouteSteps.Way[] teleports;
	/* Whether something was left to do at each stop since the run started. */
	private final boolean[] open;
	private int at;
	/* How many times the stop to show has changed. */
	private int turn;
	/* Ticks since the player got to this stop, 0 before that. */
	private int here;
	/* Whether this stop is only shown because they came near it. */
	private boolean strayed;
	private int settled;
	/* Of each kind of patch at this stop, how many are left to do and how many are growing. */
	private int[] left, grown;
	/* Whether leaving this stop now would finish it. */
	private boolean enough;
	/* What isn't in the bag yet, and the trip to the seed vault for it: null when there's none to make. */
	private List<String> missing = Collections.emptyList();
	/* What to say on the way to a part's first stop while there are things to take from the bank, or null. */
	private String bankFirst;
	/* Whether they have what the gardeners ask for, and so may want to pay. */
	private boolean paying;
	/* The stops they have stood at. */
	private final boolean[] been;
	private Stop vault;
	private boolean atVault, vaultSkipped;
	/* What to say of a part that has just been finished, null when nothing is. */
	private String partDone;

	SentRun(String id, String name, List<Stop> stops)
	{
		this.id = id;
		this.name = name;
		this.stops = stops;
		state = new char[stops.size()];
		Arrays.fill(state, TO_DO);
		open = new boolean[stops.size()];
		been = new boolean[stops.size()];
		teleports = stops.stream().map(s -> Mushtrees.then(s.way == null ? nearest(s.place) : s.way, s.place)).toArray(RouteSteps.Way[]::new);
		go(0);
	}

	/** The website's stops, with its one for the bird houses as three. */
	static List<Stop> split(List<Stop> stops)
	{
		List<Stop> out = new ArrayList<>();
		for (Stop s : stops)
		{
			if (s.jobs.isEmpty() || s.patches.size() != 1 || !HOUSES.equals(s.patches.get(0)[1]) || s.patches.get(0).length > NAMED)
			{
				out.add(s);
				continue;
			}
			String job = s.jobs.get(0), one = job.replaceFirst("^" + BIRD_HOUSES + " bird houses", "Bird house").replaceFirst("bird houses$", "bird house");
			out.add(new Stop(VALLEY, BY_VALLEY, s.way, Collections.singletonList(job.replaceFirst("^" + BIRD_HOUSES + " ", "2 ")), houses(VALLEY + " (Northeast)", VALLEY + " (Southwest)"), s.part));
			out.add(new Stop(MEADOW + " (north)", BY_NORTH, s.way, Collections.singletonList(one), houses(MEADOW + " (North)"), s.part));
			out.add(new Stop(MEADOW + " (south)", BY_SOUTH, s.way, Collections.singletonList(one), houses(MEADOW + " (South)"), s.part));
		}
		return out;
	}

	private static List<String[]> houses(String... names)
	{
		return Collections.singletonList(Stream.concat(Stream.of(ISLAND, HOUSES), Stream.of(names)).toArray(String[]::new));
	}

	/* The website's teleport to the stop nearest a place, without the steps from there; null when none is near. */
	private RouteSteps.Way nearest(WorldPoint place)
	{
		return stops.stream().filter(s -> s.way != null && s.place.distanceTo(place) <= AWAY)
			.min(Comparator.comparingInt(s -> s.place.distanceTo(place)))
			.map(s -> new RouteSteps.Way(s.way.name, s.way.land, Collections.emptyList())).orElse(null);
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

	/** Changes whenever there's another stop to show, or the same one afresh. */
	int turn()
	{
		return turn;
	}

	boolean over()
	{
		return at < 0;
	}

	/** Where to go now: the stop they're on, or the seed vault first for what's missing. */
	Stop stop()
	{
		return fetching() ? vault : stops.get(at);
	}

	/** The teleport there for a player at {@code me}, or null on foot. */
	RouteSteps.Way way(WorldPoint me)
	{
		Stop s = stop();
		if (fetching())
		{
			return s.way;
		}
		if (me != null && Mushtrees.island(me) && Mushtrees.island(s.place))
		{
			return Mushtrees.way(me, s.place);
		}
		return s.way != null || me == null || me.distanceTo2D(s.place) > AWAY ? teleports[at] : null;
	}

	boolean there()
	{
		return fetching() ? atVault : here > 0;
	}

	private boolean fetching()
	{
		return vault != null && here == 0;
	}

	/** The part of the run they're on, or null when it's all one. */
	String part()
	{
		return over() ? null : stops.get(at).part;
	}

	/** Whether they've been at a stop of these parts yet, or of the run for none. */
	boolean begun(Collection<String> parts)
	{
		return IntStream.range(0, state.length).anyMatch(i -> (been[i] || state[i] == DONE) && (parts.isEmpty() || parts.contains(stops.get(i).part)));
	}

	/** Whether the bank comes first: until then nobody has to be shown a teleport. */
	boolean banking()
	{
		return bankFirst != null && !there();
	}

	/**
	 * What isn't in the bag for the run, by name, and what of it to get from the bank and the seed vault, in words (null for
	 * nothing); {@code paying} is whether what the gardeners ask for is.
	 */
	void bring(List<String> missing, String bank, String fetch, boolean paying)
	{
		this.missing = missing;
		this.paying = paying;
		bankFirst = bank;
		String job = fetch == null || vaultSkipped ? null : fetch;
		if (!Objects.equals(job, vault == null ? null : vault.jobs.get(0)))
		{
			vault = job == null ? null : new Stop("Seed vault", VAULT, nearest(VAULT), Collections.singletonList(job), Collections.emptyList(), null);
			turn++;
		}
	}

	/** Goes on to the next stop, whatever is left here. */
	void skip()
	{
		if (!over() && fetching())
		{
			vaultSkipped = true;
			vault = null;
			turn++;
		}
		else if (!over())
		{
			leave(here > STAYED && enough ? DONE : SKIPPED);
		}
	}

	private void leave(char as)
	{
		state[at] = as;
		go(next(-1));
	}

	/* What leaving this stop makes of it. One that isn't finished keeps its turn if that hasn't come, and otherwise comes again
	   after the others. */
	private char left()
	{
		return here <= STAYED ? state[at] : enough ? DONE : at != next(-1) ? state[at] : LATER;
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
		turn++;
		here = 0;
		strayed = false;
		settled = 0;
		enough = false;
		left = new int[to < 0 ? 0 : stops.get(to).patches.size()];
		Arrays.fill(left, 1);
		grown = new int[left.length];
	}

	/* The first stop still to do other than {@code but}, then those left for later, each in turn; -1 when there is none. */
	private int next(int but)
	{
		int n = state.length;
		return IntStream.range(0, n).filter(i -> i != but && state[i] == TO_DO).findFirst().orElseGet(() ->
			IntStream.rangeClosed(1, n).map(i -> (at + i) % n).filter(i -> i != but && state[i] == LATER).findFirst().orElse(-1));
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
		atVault = vault != null && me.distanceTo(vault.place) <= HERE;
		follow(me, was == null || RouteSteps.jumped(was, me));
		if (here > 0 || me.distanceTo(stops.get(at).place) <= HERE)
		{
			here++;
			been[at] = true;
		}
		for (int i = 0; i < state.length; i++)
		{
			if (!over(i) && i != at)
			{
				boolean all = stops.get(i).patches.stream().allMatch(p -> planted(p, farm, now));
				// Done from another stop: the bird houses are close to other patches.
				state[i] = all && open[i] ? DONE : state[i];
				open[i] |= !all;
			}
		}
		Stop s = stops.get(at);
		boolean all = !s.patches.isEmpty(), known = false;
		enough = true;
		for (int i = 0; i < left.length; i++)
		{
			int[] of = patches(s.patches.get(i), farm, now);
			left[i] = of[0];
			grown[i] = of[1];
			all &= of[0] == 0;
			enough &= of[0] <= of[2];
			known |= of[3] > 0;
		}
		// Time Tracking may be off, and then nothing here can be told.
		enough |= !known;
		open[at] |= !all;
		settled = all && (open[at] || here > 0) ? settled + 1 : 0;
		if (settled > (open[at] && pays(s) ? PAYING : SETTLE))
		{
			leave(DONE);
			follow(me, true);
		}
		else if (here > 0 && away(me, was))
		{
			leave(left());
			follow(me, true);
		}
	}

	private void follow(WorldPoint me, boolean arrived)
	{
		int by = over() ? at : by(me, arrived);
		if (by != at)
		{
			state[at] = left();
			go(by);
			strayed = by != next(-1);
		}
	}

	/*
	 * The stop to do from where the player is: the one they stand at, this one first, and otherwise this one while they're near
	 * it or its teleport has just taken them. Away from it, or taken near it by any other teleport or mushtree, the nearest one
	 * takes its place; one they've left for later only once they've come back ({@code arrived}), not as they walk off. Gone
	 * again without stopping, it's back to the run's order.
	 */
	private int by(WorldPoint me, boolean arrived)
	{
		int to = Mushtrees.steps(me, stops.get(at).place), best = at;
		if (to <= HERE)
		{
			return at;
		}
		RouteSteps.Way way = teleports[at];
		boolean landed = way != null && way.landed(me);
		int near = landed || to <= NEAR && !arrived ? HERE : Math.min(NEAR, to - 1);
		if (strayed && here == 0 && !landed && me.distanceTo2D(stops.get(at).place) > AWAY && state[next(-1)] == TO_DO)
		{
			best = next(-1);
		}
		for (int i = 0; i < state.length; i++)
		{
			int far = Mushtrees.steps(me, stops.get(i).place);
			if (!over(i) && far <= near && (far <= HERE || arrived || state[i] == TO_DO))
			{
				near = far - 1;
				best = i;
			}
		}
		return best;
	}

	private boolean away(WorldPoint me, WorldPoint was)
	{
		int n = next(at);
		RouteSteps.Way way = n < 0 ? null : stops.get(n).way;
		return RouteSteps.jumped(was, me) && (me.distanceTo2D(stops.get(at).place) > AWAY || way != null && way.landed(me));
	}

	/** Whether a patch is {@code patch}, a {region, kind} or one with names. */
	static boolean of(String[] patch, Routines.Patch p)
	{
		return patch[0].equals(p.region) && kind(patch[1]).equals(kind(p.kind)) && (patch.length == NAMED || Arrays.asList(patch).lastIndexOf(p.name) >= NAMED);
	}

	/** Whether nothing is left to do with these patches: all of them are growing. One RuneLite hasn't seen may need planting. */
	private static boolean planted(String[] patch, List<Routines.Patch> farm, long now)
	{
		return patches(patch, farm, now)[0] == 0;
	}

	private static boolean growing(Routines.Patch p, long now)
	{
		return "growing".equals(p.state) && !p.readyAt(now);
	}

	private static boolean picked(Routines.Patch p, long now)
	{
		return p.readyAt(now) && p.progress == 0 && REGROW.contains(p.kind);
	}

	/** Whether nothing is left to do with a patch: it's growing, or what was on it has been picked and grows back. */
	static boolean done(Routines.Patch p, long now)
	{
		return growing(p, now) || picked(p, now);
	}

	/* How many of these patches are left to do, are growing, have been picked and grow back, and are known to RuneLite. */
	private static int[] patches(String[] patch, List<Routines.Patch> farm, long now)
	{
		int growing = 0, picked = 0, known = 0;
		for (Routines.Patch p : farm)
		{
			if (of(patch, p))
			{
				known++;
				growing += growing(p, now) ? 1 : 0;
				picked += picked(p, now) ? 1 : 0;
			}
		}
		int all = patch.length > NAMED ? patch.length - NAMED : HOUSES.equals(patch[1]) ? BIRD_HOUSES : Math.max(1, known);
		return new int[]{Math.max(0, all - growing), growing, picked, known};
	}

	/* Time Tracking lists coral with the seaweed. */
	private static String kind(String k)
	{
		return "coral".equals(k) ? "seaweed" : k;
	}

	/** The patches to do now at this stop, as {region, kind} or with names; null when nothing is left. */
	String[] todo()
	{
		return fetching() ? null : IntStream.range(0, left.length).filter(i -> left[i] > 0).mapToObj(i -> stops.get(at).patches.get(i)).findFirst().orElse(null);
	}

	/** Whether an item is what this stop's patches are planted with: "Mahogany sapling" for "then plant mahogany". */
	boolean plants(String item)
	{
		Stop s = stops.get(at);
		return IntStream.range(0, Math.min(left.length, s.jobs.size())).anyMatch(i -> left[i] > 0 && plants(s.jobs.get(i), item));
	}

	private static boolean plants(String job, String item)
	{
		String crop = item.toLowerCase(Locale.ROOT), of = crop.replaceFirst(" (sapling|seed|spore|bird house|logs)$", "");
		return !of.equals(crop) && job.toLowerCase(Locale.ROOT).contains(of);
	}

	private boolean pays(Stop s)
	{
		return paying && s.jobs.stream().anyMatch(j -> j.contains("Pay ") || j.contains("pay "));
	}

	/** The box's lines for this stop: {@code way} is how to get there, left out once they are. */
	List<RouteSteps.Line> lines(List<RouteSteps.Line> way)
	{
		List<RouteSteps.Line> out = new ArrayList<>();
		Stop s = stop();
		boolean now = there();
		if (banking())
		{
			out.add(new RouteSteps.Line(bankFirst, false, true));
			way.forEach(l -> out.add(new RouteSteps.Line(l.text, l.done, false)));
		}
		else if (!now)
		{
			out.addAll(way);
		}
		if (fetching())
		{
			out.add(new RouteSteps.Line(s.jobs.get(0), false, now));
			return out;
		}
		String lacks = now ? lacks() : "";
		if (!lacks.isEmpty())
		{
			out.add(new RouteSteps.Line("Not with you: " + lacks, false, true));
			now = false;
		}
		for (int i = 0; i < s.jobs.size(); i++)
		{
			boolean patch = i < left.length, ticked = patch && left[i] == 0, next = now && !ticked && i < Math.max(1, left.length);
			out.add(new RouteSteps.Line(s.jobs.get(i) + (patch && !ticked && grown[i] > 0 ? " (" + left[i] + " left)" : ""), ticked, next));
			now &= !next;
		}
		if (now && settled > 0 && open[at] && pays(s))
		{
			out.add(new RouteSteps.Line("Pay the gardener before you go", false, true));
		}
		return out;
	}

	/* What this stop's patches are planted with that isn't in the bag. */
	private String lacks()
	{
		return missing.stream().filter(this::plants).map(m -> m.toLowerCase(Locale.ROOT)).collect(Collectors.joining(", "));
	}

	/** Every stop that's on the run, in order, and the seed vault while that comes first, for the panel. */
	List<Row> rows()
	{
		List<Row> rows = new ArrayList<>();
		on(null).forEach(i -> {
			Stop s = stops.get(i);
			if (i == at && fetching())
			{
				rows.add(new Row(vault.name, s.part, true, false, false, vault.jobs.get(0)));
			}
			rows.add(new Row(s.name, s.part, i == at && !fetching(), state[i] == DONE, state[i] == SKIPPED, (s.way == null ? "" : s.way.name + ". ") + String.join(". ", s.jobs)));
		});
		return rows;
	}

	/** How far the run is, as "2 of 6 done". */
	String count()
	{
		return done(null) + " of " + on(null).count() + " done";
	}

	/** How far the part of the run this stop is on is, or the run itself when it's all one. */
	RouteProgress progress(List<RouteSteps.Line> lines)
	{
		String part = stops.get(at).part;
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
		int n = fetching() ? at : next(at);
		if (n < 0)
		{
			return "Last stop";
		}
		Stop s = stops.get(n);
		return "Next: " + (s.part == null || s.part.equals(stops.get(at).part) ? "" : s.part + ", ") + s.name;
	}
}
