package com.nibtracker;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The player's patches as the farm runs they're done in: herbs with the allotments and flowers beside them, trees, bird
 * houses and so on, each with how many are ready or how long until one is. Kept free of the client so it can be unit tested.
 */
final class PatchGroups
{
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
		private long soonest;

		Group(String key, String name)
		{
			this.key = key;
			this.name = name;
		}
	}

	/* Always being filled or emptied, and on the way of every herb run: not a run of its own. */
	private static final String COMPOST = "compost";

	private PatchGroups()
	{
	}

	/** The run a patch is done in: Nib Tracker's own name for it, else its kind. */
	static String key(Routines.Patch p)
	{
		return !p.run.isEmpty() ? p.run : !p.kind.isEmpty() ? p.kind : p.kindLabel;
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
			Group g = new Group(e.getKey(), name(e.getKey(), ps));
			for (Routines.Patch p : ps)
			{
				g.total += FarmRows.growing(p) ? 1 : 0;
				g.ready += FarmRows.ready(p, now) ? 1 : 0;
				g.attention += p.needsAttention() ? 1 : 0;
			}
			if (g.total + g.attention == 0)
			{
				continue;
			}
			g.soonest = FarmRows.soonest(ps, now);
			Routines.Patch next = FarmRows.next(ps, now);
			g.wait = g.ready > 0 ? "" : next == null ? FarmRows.idle(ps) : Routines.left(next.readyAt - now);
			// The picture is of the run's own kind (a herb, not the allotment beside it), whichever is ready first.
			g.itemId = ps.stream().filter(p -> p.itemId > 0)
				.min(Comparator.comparing((Routines.Patch p) -> !p.kind.equals(e.getKey())).thenComparing(p -> !FarmRows.growing(p))
					.thenComparing(p -> FarmRows.soonest(p, now)))
				.map(p -> p.itemId).orElse(FarmGroups.kindIcon(ps.get(0).kind));
			out.add(g);
		}
		out.sort(Comparator.comparing((Group g) -> g.ready == 0).thenComparing(g -> g.soonest).thenComparing(g -> g.name));
		return out;
	}

	/** "Herbs, allotments and flowers", the run's own kind first. */
	private static String name(String key, List<Routines.Patch> ps)
	{
		List<String> labels = ps.stream()
			.sorted(Comparator.comparing((Routines.Patch p) -> !p.kind.equals(key)).thenComparing(p -> p.kindLabel))
			.map(p -> p.kindLabel).filter(l -> !l.isEmpty()).distinct().collect(Collectors.toList());
		if (labels.isEmpty())
		{
			return "Patches";
		}
		StringBuilder out = new StringBuilder(labels.get(0));
		for (int i = 1; i < labels.size(); i++)
		{
			out.append(i == labels.size() - 1 ? " and " : ", ").append(labels.get(i).toLowerCase());
		}
		return out.toString();
	}
}
