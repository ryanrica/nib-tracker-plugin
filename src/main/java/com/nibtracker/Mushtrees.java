package com.nibtracker;

import java.util.Collections;
import lombok.RequiredArgsConstructor;
import net.runelite.api.coords.WorldPoint;

/**
 * Fossil Island's magic mushtrees, which are the quick way between its bird houses and hardwood patches. Pure, so it can be
 * tested. https://oldschool.runescape.wiki/w/Magic_Mushtree
 */
final class Mushtrees
{
	@RequiredArgsConstructor
	private enum Tree
	{
		HILL("House on the Hill", new WorldPoint(3764, 3879, 1)),
		VALLEY("Verdant Valley", new WorldPoint(3760, 3758, 0)),
		MEADOW("Mushroom Meadow", new WorldPoint(3676, 3871, 0));

		/* As the tree's own menu has it. */
		final String called;
		final WorldPoint at;
	}

	/* What a trip by tree is worth in tiles walked. */
	private static final int TRIP = 14;
	private static final String PENDANT = "Digsite pendant";
	private static final WorldPoint PENDANT_LANDS = new WorldPoint(3763, 3869, 1);

	/* From each tree to each other, made once: a run tells its ways apart by which one it is. */
	private static final RouteSteps.Way[][] WAYS = new RouteSteps.Way[Tree.values().length][Tree.values().length];

	static
	{
		for (Tree from : Tree.values())
		{
			for (Tree to : Tree.values())
			{
				RouteSteps.Way w = new RouteSteps.Way("Take the Magic Mushtree to " + to.called, to.at, Collections.emptyList());
				w.clicks = Collections.singletonList(new RouteClick("Magic Mushtree", "Use", from.at, null, to.called, 0));
				WAYS[from.ordinal()][to.ordinal()] = w;
			}
		}
	}

	private Mushtrees()
	{
	}

	static boolean island(WorldPoint p)
	{
		return p.getX() > 3630 && p.getX() < 3850 && p.getY() > 3685 && p.getY() < 3910;
	}

	private static Tree nearest(WorldPoint p)
	{
		Tree near = p.getPlane() == 1 ? Tree.HILL : Tree.VALLEY;
		for (Tree t : Tree.values())
		{
			near = p.getPlane() != 1 && p.distanceTo2D(t.at) < p.distanceTo2D(near.at) ? t : near;
		}
		return near;
	}

	/** The mushtrees to take between two places on the island, or null where walking is as quick. The house on the hill is upstairs. */
	static RouteSteps.Way way(WorldPoint from, WorldPoint to)
	{
		if (!island(from) || !island(to))
		{
			return null;
		}
		Tree a = nearest(from), b = nearest(to);
		boolean walk = a == b || from.getPlane() == to.getPlane() && from.distanceTo2D(to) <= byTree(from, a, b, to);
		return walk ? null : WAYS[a.ordinal()][b.ordinal()];
	}

	private static int byTree(WorldPoint from, Tree a, Tree b, WorldPoint to)
	{
		return from.distanceTo2D(a.at) + TRIP + b.at.distanceTo2D(to);
	}

	/** How far it is, by mushtree where that's quicker. */
	static int steps(WorldPoint from, WorldPoint to)
	{
		return way(from, to) == null ? from.distanceTo(to) : byTree(from, nearest(from), nearest(to), to);
	}

	/** A teleport to a place, with the mushtree to take from where it lands. */
	static RouteSteps.Way then(RouteSteps.Way teleport, WorldPoint place)
	{
		RouteSteps.Way tree = teleport == null ? null : way(teleport.land, place);
		if (tree == null)
		{
			return teleport;
		}
		RouteSteps.Way w = new RouteSteps.Way(teleport.name, teleport.land, Collections.singletonList(tree.name));
		w.clicks = tree.clicks;
		return w;
	}

	/** The pendant as its menu has it, where the website only says which item takes you to the island; null for any other teleport. */
	static RouteSteps.Way pendant(String teleport)
	{
		return teleport.startsWith(PENDANT) ? new RouteSteps.Way(PENDANT + ": Fossil Island", PENDANT_LANDS, Collections.emptyList()) : null;
	}
}
