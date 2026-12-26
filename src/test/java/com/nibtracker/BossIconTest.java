package com.nibtracker;

import static org.junit.Assert.assertEquals;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

public class BossIconTest
{
	@Test
	public void aBossIsItsPetHoweverItsNameIsWritten()
	{
		assertEquals(ItemID.VORKATHPET, BossIcon.item("Vorkath"));
		assertEquals(ItemID.WHISPERERPET, BossIcon.item("The Whisperer"));
		assertEquals(ItemID.ARMADYLPET, BossIcon.item("Kree'Arra"));
		assertEquals(ItemID.INFERNOPET, BossIcon.item("TzKal-Zuk"));
	}

	@Test
	public void anythingElseHasNone()
	{
		assertEquals(0, BossIcon.item("Falador farm"));
		assertEquals(0, BossIcon.item(""));
	}
}
