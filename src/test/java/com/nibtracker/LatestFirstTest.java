package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.Test;

public class LatestFirstTest
{
	private static final long NOW = 1_800_000_000L;
	private LatestFirst latest = new LatestFirst(null);

	private void look(String id, String measure, LatestFirst.Kind kind, long now)
	{
		latest.look(id, id, measure, kind, false, now);
	}

	private String sorted(Set<String> starred, String... ids)
	{
		List<GoalLayout.Group> goals = new ArrayList<>();
		double progress = 0;
		for (String id : ids)
		{
			progress += .1;
			goals.add(new GoalLayout.Group(new GoalsPanel.Row(id, "Skills", id, "", "", progress, false, 0, null, null, -1, null), Collections.emptyList()));
		}
		latest.sort(goals, starred);
		return goals.stream().map(g -> g.main.id).collect(Collectors.joining(" "));
	}

	@Test
	public void theGoalThatMovedLastComesFirst()
	{
		look("a", "1", LatestFirst.Kind.STEP, NOW);
		look("b", "1", LatestFirst.Kind.STEP, NOW);
		look("c", "1", LatestFirst.Kind.STEP, NOW);
		look("a", "2", LatestFirst.Kind.STEP, NOW + 60);
		assertEquals("a c b", sorted(Collections.emptySet(), "a", "b", "c"));
		look("b", "2", LatestFirst.Kind.STEP, NOW + 120);
		assertEquals("b a c", sorted(Collections.emptySet(), "a", "b", "c"));
	}

	@Test
	public void beforeAnythingMovesTheSlayerTaskThenStarredThenFurthestAlong()
	{
		assertEquals(GoalTracker.SLAYER_TASK + " b c a", sorted(Collections.singleton("b"), GoalTracker.SLAYER_TASK, "a", "b", "c"));
	}

	@Test
	public void aKillComesBeforeTheXpItGave()
	{
		look("kills", "1", LatestFirst.Kind.STEP, NOW);
		look("slayer", "1", LatestFirst.Kind.XP, NOW);
		look("hitpoints", "1", LatestFirst.Kind.HITPOINTS, NOW);
		look("kills", "2", LatestFirst.Kind.STEP, NOW + 10);
		look("slayer", "2", LatestFirst.Kind.XP, NOW + 11);
		look("hitpoints", "2", LatestFirst.Kind.HITPOINTS, NOW + 12);
		assertEquals("kills slayer hitpoints", sorted(Collections.emptySet(), "hitpoints", "slayer", "kills"));
	}

	@Test
	public void theFirstLookAndTheWebsiteCatchingUpMoveNothing()
	{
		look("a", "1", LatestFirst.Kind.STEP, NOW);
		latest.look("a", "a", "2", LatestFirst.Kind.STEP, true, NOW + 5);
		assertNull(latest.save(NOW + 10));
		look("a", "3", LatestFirst.Kind.STEP, NOW + 20);
		assertNotNull(latest.save(NOW + 20));
	}

	@Test
	public void aPartMovesTheGoalItsIn()
	{
		latest.look("part", "whole", "1", LatestFirst.Kind.STEP, false, NOW);
		latest.look("part", "whole", "2", LatestFirst.Kind.STEP, false, NOW + 5);
		assertEquals("whole other", sorted(Collections.emptySet(), "other", "whole"));
	}

	@Test
	public void theOrderIsKeptAcrossARestartAndNotSavedEveryTick()
	{
		look("a", "1", LatestFirst.Kind.STEP, NOW);
		look("b", "1", LatestFirst.Kind.STEP, NOW);
		look("a", "2", LatestFirst.Kind.STEP, NOW + 5);
		assertNotNull(latest.save(NOW + 5));
		look("a", "3", LatestFirst.Kind.STEP, NOW + 10);
		assertNull("same order, a moment later", latest.save(NOW + 10));
		look("b", "2", LatestFirst.Kind.STEP, NOW + 15);
		String saved = latest.save(NOW + 15);
		latest = new LatestFirst(saved);
		assertNull(latest.save(NOW + 20));
		assertEquals("b a c", sorted(Collections.emptySet(), "a", "b", "c"));
	}

	@Test
	public void aSavedValueThatMakesNoSenseIsLeftOut()
	{
		latest = new LatestFirst("a\tnot a time\n\nb\t" + NOW + "\nc");
		assertEquals("b c a", sorted(Collections.emptySet(), "a", "b", "c"));
	}
}
