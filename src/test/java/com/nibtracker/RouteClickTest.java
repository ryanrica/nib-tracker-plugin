package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

/** Which person or object near the entrance is the one to click. */
public class RouteClickTest
{
	private static final WorldPoint AT = new WorldPoint(1, 1, 0);

	private static int fit(String name, String option, String seen, String... actions)
	{
		return new RouteClick(name, option, AT, null).fit(seen, actions);
	}

	@Test
	public void theNamedThingWithTheOptionFitsBest()
	{
		int both = fit("Torfinn", "Ungael", "Torfinn", "Talk-to", null, "Ungael");
		int name = fit("Torfinn", "Ungael", "Torfinn", "Talk-to"); // before the first trip
		int option = fit("Web tunnel", "Squeeze-through", "Tunnel", "Squeeze-through");
		assertTrue(both > name && name > option && option > 0);
	}

	@Test
	public void readsNamesAsTheGameWritesThem()
	{
		assertEquals(fit("Thick web", "", "Thick Web", "Enter-crypt"), fit("thick web", "", "<col=00ffff>Thick Web</col>", "Enter-crypt"));
		assertTrue(fit("Thick web", "", "Thick\u00a0Web", "Enter-crypt") > 0);
	}

	@Test
	public void neverPointsAtSomethingElse()
	{
		assertEquals(0, fit("Torfinn", "Ungael", "Fremennik", "Talk-to"));
		assertEquals(0, fit("Cave", "Enter", "Rock", (String) null));
		assertEquals(0, fit("Cave", "Enter", null, (String[]) null));
		assertEquals(0, fit("Cave", "Enter", "null", "Enter"));
		assertEquals(0, fit("Mole hill", "", "Tree", "Chop down"));
	}

	@Test
	public void somethingWithNothingToClickIsLeftAlone()
	{
		assertEquals(0, fit("Cave", "Enter", "Cave", null, null));
	}

	@Test
	public void withNoNameAnyWayInWillDo()
	{
		assertTrue(fit("", "", "Door", "Open") > 0);
		assertTrue(fit("", "", "Crevice", "Jump-Down", "Peek") > 0);
		assertTrue(fit("", "", "Rocks", "Climb-over") > 0);
		assertEquals(0, fit("", "", "Tree", "Chop down"));
		assertEquals(0, fit("", "", "Bank chest", "Use"));
	}
}
