package com.nibtracker;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Which runes a tome, a staff or a rune of two elements does for. */
public class RuneSourceTest
{
	private static void worn(String want, String... names)
	{
		for (String name : names)
		{
			assertEquals(name, want, String.join(", ", RuneSource.worn(name)));
		}
	}

	@Test
	public void aTomeOrAnElementalStaffGivesItsRunes()
	{
		worn("Fire rune", "Tome of fire", "Staff of fire", "Fire battlestaff", "Mystic fire staff");
		worn("Water rune", "Tome of water", "Staff of water", "Kodai wand", "Staff of the dead", "Toxic staff of the dead", "Staff of light", "Staff of balance");
		worn("Earth rune", "Tome of earth", "Earth battlestaff");
		worn("Air rune", "Staff of air");
		worn("Air rune, Earth rune", "Dust battlestaff", "Mystic dust staff");
		worn("Earth rune, Fire rune", "Lava battlestaff", "Mystic lava staff (or)");
	}

	@Test
	public void anEmptyTomeAndOtherGearGiveNone()
	{
		worn("", "Tome of fire (empty)", "Dramen staff", "Lunar staff", "Fire cape", "Water rune", "Magic secateurs", "Trident of the seas", "Air tiara");
	}

	@Test
	public void aRuneOfTwoElementsDoesForBoth()
	{
		assertEquals("[Air rune, Earth rune]", RuneSource.held("Dust rune").toString());
		assertEquals("[Water rune, Fire rune]", RuneSource.held("Steam rune").toString());
		assertEquals("[]", RuneSource.held("Fire rune").toString());
		assertEquals("[]", RuneSource.held("Dust battlestaff").toString());
	}
}
