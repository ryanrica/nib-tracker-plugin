package com.nibtracker;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * The player's patches as the farm runs they're done in: herbs with the allotments and flowers beside them, trees, bird
 * houses and so on, each with how many are ready or how long until one is. Kept free of the client so it can be unit tested.
 */
final class PatchGroups
{
	@RequiredArgsConstructor
	static final class Group
	{
		final String key;
		final String name;
		/* Growing or ready, how many of those are ready, and how many are diseased or dead. */
		int total;
		int ready;
		int attention;
		/* "22m" until the first is ready, or what to say with no timer (Growing); empty once one is ready. */
		String wait = "";
		int itemId;
		/* Saved on the website, which has its gear. */
		boolean saved;
		/* Its patches' ids, and its stops in the order to do them (see FarmPlan). */
		final Set<String> patches = new HashSet<>();
		List<FarmPlan.Stop> stops = Collections.emptyList();
		private long soonest;

		/** Whether there's something to do on it: in one of the player's own, also a patch that's empty or that RuneLite hasn't seen. */
		boolean start()
		{
			return ready > 0 || OwnRuns.own(key) && patches.size() > total;
		}
	}

	/* Always being filled or emptied, and on the way of every herb run: not a run of its own. */
	static final String COMPOST = "compost";

	private static final Comparator<Group> READY_FIRST = Comparator.comparing((Group g) -> g.ready == 0).thenComparing(g -> g.soonest).thenComparing(g -> g.name);

	private PatchGroups()
	{
	}

	/** The run a patch is done in: Nib Tracker's own name for it, else its kind. */
	static String key(Routines.Patch p)
	{
		return !p.run.isEmpty() ? p.run : !p.kind.isEmpty() ? p.kind : p.kindLabel;
	}

	/**
	 * The player's own runs and those saved on the website, and what's in none of them by kind: ready ones first, then the
	 * soonest. An own run kept off the first page leaves its patches with their kinds, so they still show there.
	 */
	static List<Group> of(Collection<Routines.Patch> farm, List<Routines.Run> saved, Set<String> hidden, long now)
	{
		List<Routines.Patch> rest = new ArrayList<>(farm);
		List<Group> out = new ArrayList<>();
		for (Routines.Run r : saved)
		{
			List<Routines.Patch> ps = farm.stream().filter(p -> r.patches.stream().anyMatch(q -> SentRun.of(q, p))).collect(Collectors.toList());
			Group g = group(r.id, r.name, r.patches.get(0)[1], ps, now);
			g.saved = !OwnRuns.own(r.id);
			if (!g.saved)
			{
				// Also those RuneLite has nothing on, such as bird houses left empty.
				r.patches.forEach(q -> g.patches.add(q[0] + "|" + q[2] + "|" + q[1]));
				g.wait = ps.isEmpty() ? g.patches.size() == 1 ? "1 patch" : g.patches.size() + " patches" : g.wait;
			}
			out.add(g);
			if (g.saved || !hidden.contains(g.key))
			{
				rest.removeAll(ps);
			}
		}
		out.addAll(of(rest, now));
		out.sort(READY_FIRST);
		return out;
	}

	/** The patches less those only in runs the player has hidden: one that's in a run still shown stays. */
	static List<Routines.Patch> without(Collection<Routines.Patch> farm, List<Group> runs, Set<String> hidden)
	{
		Set<String> shown = runs.stream().filter(g -> !hidden.contains(g.key)).flatMap(g -> g.patches.stream()).collect(Collectors.toSet());
		return farm.stream().filter(p -> shown.contains(p.id())).collect(Collectors.toList());
	}

	/** Every run with something planted: ready ones first, then the soonest. */
	static List<Group> of(Collection<Routines.Patch> farm, long now)
	{
		Map<String, List<Routines.Patch>> byRun = new LinkedHashMap<>();
		for (Routines.Patch p : farm)
		{
			if (!COMPOST.equals(p.kind))
			{
				byRun.computeIfAbsent(key(p), k -> new ArrayList<>()).add(p);
			}
		}
		List<Group> out = new ArrayList<>();
		for (Map.Entry<String, List<Routines.Patch>> e : byRun.entrySet())
		{
			List<Routines.Patch> ps = e.getValue();
			Group g = group(e.getKey(), name(e.getKey(), ps), e.getKey(), ps, now);
			if (g.total + g.attention > 0)
			{
				out.add(g);
			}
		}
		out.sort(READY_FIRST);
		return out;
	}

	/** The runs that have become ready to do again: everything growing in them has grown since {@code was}, which is kept up to date here. */
	static List<Group> justReady(List<Group> runs, Map<String, Boolean> was)
	{
		return runs.stream().filter(g -> g.total > 0 && Boolean.FALSE.equals(was.put(g.key, g.ready == g.total)) && g.ready == g.total).collect(Collectors.toList());
	}

	private static Group group(String key, String name, String kind, List<Routines.Patch> ps, long now)
	{
		Group g = new Group(key, name);
		for (Routines.Patch p : ps)
		{
			g.total += FarmRows.growing(p) ? 1 : 0;
			g.ready += FarmRows.ready(p, now) ? 1 : 0;
			g.attention += p.needsAttention() ? 1 : 0;
			g.patches.add(p.id());
		}
		g.soonest = FarmRows.soonest(ps, now);
		Routines.Patch next = FarmRows.next(ps, now);
		g.wait = g.ready > 0 || ps.isEmpty() ? "" : next == null ? FarmRows.idle(ps) : Routines.left(next.readyAt - now);
		// The picture is of the run's own kind (a herb, not the allotment beside it), whichever is ready first.
		g.itemId = ps.stream().filter(p -> p.itemId > 0)
			.min(Comparator.comparing((Routines.Patch p) -> !p.kind.equals(kind)).thenComparing(p -> !FarmRows.growing(p))
				.thenComparing(p -> FarmRows.soonest(p, now)))
			.map(p -> p.itemId).orElse(FarmGroups.kindIcon(ps.isEmpty() ? kind : ps.get(0).kind));
		return g;
	}

	/** "Herbs, allotments and flowers", the run's own kind first. */
	private static String name(String key, List<Routines.Patch> ps)
	{
		List<String> labels = ps.stream()
			.sorted(Comparator.comparing((Routines.Patch p) -> !p.kind.equals(key)).thenComparing(p -> p.kindLabel))
			.map(p -> p.kindLabel).filter(l -> !l.isEmpty()).distinct().collect(Collectors.toList());
		return labels.isEmpty() ? "Patches" : join(labels);
	}

	static String join(List<String> labels)
	{
		StringBuilder out = new StringBuilder(labels.get(0));
		for (int i = 1; i < labels.size(); i++)
		{
			out.append(i == labels.size() - 1 ? " and " : ", ").append(labels.get(i).toLowerCase());
		}
		return out.toString();
	}
}
