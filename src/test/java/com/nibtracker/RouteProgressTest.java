package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class RouteProgressTest
{
	private static RouteSteps.Line line(String text, boolean done, boolean now)
	{
		return new RouteSteps.Line(text, done, now);
	}

	@Test
	public void aRouteCountsItsSteps()
	{
		RouteProgress p = RouteProgress.route("Vorkath", Arrays.asList(line("1. Teleport: Fremennik sea boots", true, false),
			line("2. Take the boat to Ungael", false, true), line("3. Climb over the ice chunks", false, false)));
		assertNull(p.run);
		assertEquals("Vorkath", p.place);
		assertEquals("Take the boat to Ungael", p.step);
		assertEquals(1, p.done);
		assertEquals(3, p.total);
	}

	@Test
	public void aChoiceOfTeleportsIsOneStepWithNothingToCount()
	{
		RouteProgress p = RouteProgress.route("Vorkath", Arrays.asList(line("Teleport with one of these:", false, true),
			line("- Fremennik sea boots", false, false), line("- House portal", false, false)));
		assertEquals("Teleport: Fremennik sea boots or House portal", p.step);
		assertEquals(0, p.total);
	}

	@Test
	public void aRunCountsItsStops()
	{
		RouteProgress p = RouteProgress.run("Herb run", "Catherby", "2 of 6 done", Collections.singletonList(line("Pick ranarr, plant ranarr", false, true)));
		assertEquals("Herb run", p.run);
		assertEquals("Catherby", p.place);
		assertEquals("Pick ranarr, plant ranarr", p.step);
		assertEquals(2, p.done);
		assertEquals(6, p.total);
	}

	@Test
	public void theSameProgressIsEqualSoThePanelIsOnlyDrawnOnAChange()
	{
		assertEquals(RouteProgress.route("Vorkath", Collections.emptyList()), RouteProgress.route("Vorkath", Collections.emptyList()));
	}
}
