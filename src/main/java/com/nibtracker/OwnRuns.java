package com.nibtracker;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The farm runs the player puts together in the side panel, from any patches: only some herbs, or trees and bird houses in
 * one. Each is a list saved beside the favourites, called "mine:3:Trees and bird houses". Pure, so it can be tested.
 */
final class OwnRuns
{
	private static final String ID = "mine:";
	static final int MAX_NAME = 30;

	private OwnRuns()
	{
	}

	static boolean own(String id)
	{
		return id.startsWith(ID);
	}

	/** The runs in the player's saved lists, the first made first. */
	static List<Routines.Run> of(Map<String, Set<String>> lists)
	{
		List<Routines.Run> out = new ArrayList<>();
		lists.forEach((key, ids) -> {
			int name = key.indexOf(':', ID.length()) + 1;
			List<String[]> patches = new ArrayList<>();
			if (own(key) && name > 0)
			{
				ids.stream().map(id -> id.split("\\|", 3)).filter(p -> p.length == 3).forEach(p -> patches.add(new String[]{p[0], p[2], p[1]}));
			}
			if (!patches.isEmpty())
			{
				out.add(new Routines.Run(key.substring(0, name - 1), key.substring(name), patches));
			}
		});
		return out;
	}

	/** Saves a run with these patches, in place of the one with this id, or as a new one for null. Gives its id. */
	static String save(Map<String, Set<String>> lists, String id, String name, Collection<String> patches)
	{
		int next = 1;
		for (Routines.Run r : of(lists))
		{
			next = Math.max(next, number(r.id) + 1);
		}
		String to = id == null ? ID + next : id;
		lists.keySet().removeIf(key -> key.startsWith(to + ":"));
		lists.put(to + ":" + clean(name), new LinkedHashSet<>(patches));
		return to;
	}

	/** Deletes a run, and what was picked for it on the first page. */
	static void delete(Map<String, Set<String>> lists, String id)
	{
		lists.keySet().removeIf(key -> key.startsWith(id + ":"));
		lists.values().forEach(ids -> ids.remove(id));
	}

	private static int number(String id)
	{
		String n = id.substring(ID.length());
		return n.matches("\\d{1,6}") ? Integer.parseInt(n) : 0;
	}

	/* The saved lists are split on = and control characters, and the game reads <> as colours. */
	private static String clean(String name)
	{
		String s = name.replaceAll("[=<>\\p{Cntrl}]", " ").trim();
		return s.substring(0, Math.min(MAX_NAME, s.length())).trim();
	}
}
