package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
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
	public void boxesGroupByBoxInFirstSeenOrder()
	{
		GoalOverlay.Entry e1 = entry("A", "one", false);
		GoalOverlay.Entry e2 = entry("B", "two", false);
		GoalOverlay.Entry e3 = entry("A", "three", false);
		List<Map.Entry<String, List<GoalOverlay.Entry>>> boxes = GoalOverlay.boxes(Arrays.asList(e1, e2, e3));
		assertEquals(2, boxes.size());
		assertEquals("A", boxes.get(0).getKey());
		assertEquals(Arrays.asList(e1, e3), boxes.get(0).getValue());
		assertEquals("B", boxes.get(1).getKey());
		assertEquals(Collections.singletonList(e2), boxes.get(1).getValue());
		assertSame(e2, boxes.get(1).getValue().get(0));
	}

	@Test
	public void anOldGroupPinKeepsItsOwnBoxBesideItsTabsSinglePins()
	{
		GoalOverlay.Entry oldDailies = entry("legacy:dailies", "Daily tasks", false);
		GoalOverlay.Entry oneDaily = entry("Daily tasks", "Herb run", true);
		GoalOverlay.Entry oldFarming = entry("legacy:farming", "Farming", true);
		GoalOverlay.Entry onePatch = entry("Farming", "Ranarr", true);
		GoalOverlay.Entry oldHerbs = entry("legacy:farming:Herbs", "Herbs", true);
		GoalOverlay.Entry herbKind = entry("Herbs", "Herbs", true);
		List<Map.Entry<String, List<GoalOverlay.Entry>>> boxes = GoalOverlay.boxes(
			Arrays.asList(oldDailies, oneDaily, oldFarming, onePatch, oldHerbs, herbKind));
		assertEquals(6, boxes.size());
		for (Map.Entry<String, List<GoalOverlay.Entry>> b : boxes)
		{
			assertEquals(1, b.getValue().size());
			// No title, so the legacy key never shows.
			assertNull(GoalOverlay.heading(b.getKey(), b.getValue()));
		}
	}

	@Test
	public void noEntriesNoBoxes()
	{
		assertTrue(GoalOverlay.boxes(Collections.emptyList()).isEmpty());
	}

	@Test
	public void onlyAFavouritesListHasATitle()
	{
		List<GoalOverlay.Entry> farming = Arrays.asList(entry("Farming", "a", true), entry("Farming", "b", true), entry("Farming", "c", false));
		assertNull(GoalOverlay.heading("Farming", farming));
		assertEquals("★ Farming favourites · 2 ready", GoalOverlay.heading("★ Farming favourites", farming));
		assertEquals("★ Daily tasks favourites · 2 due", GoalOverlay.heading("★ Daily tasks favourites", farming));
		assertEquals("★ Skills favourites", GoalOverlay.heading("★ Skills favourites", Collections.singletonList(entry("", "a", false))));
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
