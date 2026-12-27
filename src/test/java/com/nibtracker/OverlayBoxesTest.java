package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class OverlayBoxesTest
{
	private static GoalOverlay.Entry entry(String box, String title, boolean ready)
	{
		return new GoalOverlay.Entry(box, null, title, "1", "", -1, ready, null);
	}

	@Test
	public void whatBelongsTogetherIsSideBySideInFirstSeenOrder()
	{
		GoalOverlay.Entry e1 = entry("A", "one", false), e2 = entry("B", "two", false), e3 = entry("A", "three", false);
		assertEquals(Arrays.asList(e1, e3, e2), GoalOverlay.together(Arrays.asList(e1, e2, e3)));
	}

	@Test
	public void valuesShortEnoughForASquare()
	{
		assertEquals("84", GoalOverlay.shorten("84 left", .5));
		assertEquals("5", GoalOverlay.shorten("5 ready", 1));
		assertEquals("3", GoalOverlay.shorten("3 due", .5));
		assertEquals("93/99", GoalOverlay.shorten("93/99", .55));
		assertEquals("73%", GoalOverlay.shorten("731/1,000", .731));
		assertEquals("Ready", GoalOverlay.shorten("Ready · then see Guildmaster Jane", 1));
		assertEquals("14h", GoalOverlay.shorten("Resets in 14h 3m", -1));
		assertEquals("2d", GoalOverlay.shorten("2d 3h", .1));
		assertEquals("12m", GoalOverlay.shorten("12m", .1));
		assertEquals("Begun", GoalOverlay.shorten("In progress", -1));
		assertEquals("60", GoalOverlay.shorten("60", -1));
		// Classic has room for the whole of it.
		assertEquals("3 ready", GoalOverlay.words("3 ready"));
		assertEquals("Ready", GoalOverlay.words("Ready · then see Guildmaster Jane"));
		assertEquals("14h 3m", GoalOverlay.words("Resets in 14h 3m"));
	}

	private static Routines.Patch patch(String region, String name)
	{
		return new Routines.Patch(region, name, "herb", "Ranarr", 0, 0, true);
	}

	@Test
	public void regionPinShowsOnlyThatRegion()
	{
		List<Routines.Patch> farm = Arrays.asList(patch("Farming Guild", "Herb"), patch("Catherby", "Herb"), patch("Farming Guild", "Tree"));
		Map<String, List<Routines.Patch>> shown = GoalTracker.pinnedRegions(
			Collections.singleton(Favourites.regionPin("Farming Guild")), farm);
		assertEquals(1, shown.size());
		assertEquals(Arrays.asList(farm.get(0), farm.get(2)), shown.get("Farming Guild"));
		assertTrue(GoalTracker.pinnedRegions(Collections.singleton(Favourites.regionPin("Falador")), farm).isEmpty());
	}
}
