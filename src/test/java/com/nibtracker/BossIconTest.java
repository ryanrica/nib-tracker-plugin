package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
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
	public void theHiscoresNamesAreTidied()
	{
		assertEquals(ItemID.GAUNTLETPET_CORRUPT, BossIcon.item("the_corrupted_gauntlet"));
		assertEquals("Corrupted Gauntlet", BossIcon.name("the_corrupted_gauntlet"));
		assertEquals("Vet'ion", BossIcon.name("vetion"));
		assertEquals("some new boss", BossIcon.name("some_new_boss"));
		GoalProgress.Goal g = GoalProgress.parse(new Gson().fromJson("[{id:'1',type:'kc',title:'500 the_corrupted_gauntlet kc',params:{boss:'the_corrupted_gauntlet',count:500}}]", JsonArray.class)).get(0);
		assertEquals("500 Corrupted Gauntlet kc", g.title);
		assertEquals("the_corrupted_gauntlet", g.str("boss"));
	}

	/* Every boss the website can set a goal for (WOM_BOSSES in its boss-counts.js). */
	@Test
	public void everyBossHasAPictureAndAName()
	{
		for (String boss : ("abyssal_sire alchemical_hydra amoxliatl araxxor artio barrows_chests brutus bryophyta callisto calvarion cerberus chambers_of_xeric "
			+ "chambers_of_xeric_challenge_mode chaos_elemental chaos_fanatic commander_zilyana corporeal_beast crazy_archaeologist dagannoth_prime dagannoth_rex "
			+ "dagannoth_supreme deranged_archaeologist doom_of_mokhaiotl duke_sucellus general_graardor giant_mole grotesque_guardians hespori kalphite_queen "
			+ "king_black_dragon kraken kreearra kril_tsutsaroth lunar_chests mad_angel maggot_king mimic nex nightmare phosanis_nightmare obor phantom_muspah sarachnis "
			+ "scorpia scurrius shellbane_gryphon skotizo sol_heredit spindel tempoross the_gauntlet the_corrupted_gauntlet the_hueycoatl the_leviathan the_royal_titans "
			+ "the_whisperer theatre_of_blood theatre_of_blood_hard_mode thermonuclear_smoke_devil tombs_of_amascut tombs_of_amascut_expert tzkal_zuk tztok_jad vardorvis "
			+ "venenatis vetion vorkath wintertodt yama zalcano zulrah").split(" "))
		{
			assertTrue(boss, BossIcon.item(boss) > 0);
			assertTrue(boss, BossIcon.name(boss).matches("[A-Z][A-Za-z' -]+"));
		}
	}

	@Test
	public void anythingElseHasNone()
	{
		assertEquals(0, BossIcon.item("Falador farm"));
		assertEquals(0, BossIcon.item(""));
	}
}
