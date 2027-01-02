package com.nibtracker;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.game.ItemVariationMapping;
import org.junit.Test;

/** Which charges and doses of an item do for the one the website sent. */
public class ItemVersionsTest
{
	/* By their names, in RuneLite's order. */
	private static List<String> of(String item, String... all)
	{
		List<String> names = Arrays.asList(all);
		return ItemVersions.of(names.indexOf(item), IntStream.range(0, all.length).boxed().collect(Collectors.toList()), names::get).stream().map(names::get).collect(Collectors.toList());
	}

	@Test
	public void theNextOneDownComesFirst()
	{
		assertEquals(Arrays.asList("Digsite pendant (5)", "Digsite pendant (4)", "Digsite pendant (3)", "Digsite pendant (2)", "Digsite pendant (1)"),
			of("Digsite pendant (5)", "Digsite pendant (1)", "Digsite pendant (2)", "Digsite pendant (3)", "Digsite pendant (4)", "Digsite pendant (5)"));
		assertEquals("The one sent, then the most charges.", Arrays.asList("Games necklace(3)", "Games necklace(8)", "Games necklace(1)"), of("Games necklace(3)", "Games necklace(8)", "Games necklace(3)", "Games necklace(1)"));
	}

	@Test
	public void anEmptyOneDoesNotDoForACharged()
	{
		String[] glory = {"Amulet of glory", "Amulet of glory(1)", "Amulet of glory(4)", "Amulet of glory (t)", "Amulet of glory (t4)", "Amulet of eternal glory"};
		assertEquals(Arrays.asList("Amulet of glory(4)", "Amulet of eternal glory", "Amulet of glory (t4)", "Amulet of glory(1)"), of("Amulet of glory(4)", glory));
		assertEquals("Worn for its bonuses, any does.", glory.length, of("Amulet of glory", glory).size());
		assertEquals(Arrays.asList("Xeric's talisman"), of("Xeric's talisman", "Xeric's talisman (inert)", "Xeric's talisman"));
		assertEquals(Arrays.asList("Toxic blowpipe"), of("Toxic blowpipe", "Toxic blowpipe (empty)", "Toxic blowpipe"));
	}

	@Test
	public void namesWithNoChargesAllDo()
	{
		assertEquals(Arrays.asList("Graceful hood", "Graceful hood", "Graceful hood"), of("Graceful hood", "Graceful hood", "Graceful hood", "Graceful hood"));
		assertEquals(Arrays.asList("Ardougne cloak 2", "Ardougne cloak 1", "Ardougne cloak 3"), of("Ardougne cloak 2", "Ardougne cloak 1", "Ardougne cloak 2", "Ardougne cloak 3"));
		assertEquals(Arrays.asList("Spade"), of("Spade", "Spade"));
	}

	@Test
	public void runeLiteKnowsEveryChargeAsOneItem()
	{
		int[][] first = {{ItemID.NECKLACE_OF_DIGSITE_5, ItemID.NECKLACE_OF_DIGSITE_1}, {ItemID.RING_OF_DUELING_8, ItemID.RING_OF_DUELING_1}, {ItemID.NECKLACE_OF_MINIGAMES_8, ItemID.NECKLACE_OF_MINIGAMES_1},
			{ItemID.JEWL_NECKLACE_OF_SKILLS_6, ItemID.JEWL_NECKLACE_OF_SKILLS_1}, {ItemID.AMULET_OF_GLORY_6, ItemID.AMULET_OF_GLORY_1}, {ItemID.RING_OF_WEALTH_5, ItemID.RING_OF_WEALTH_1}, {ItemID.NECKLACE_OF_PASSAGE_5, ItemID.NECKLACE_OF_PASSAGE_1}};
		List<Integer> apart = new ArrayList<>();
		for (int[] i : first)
		{
			if (!ItemVariationMapping.getVariations(ItemVariationMapping.map(i[0])).contains(i[1]))
			{
				apart.add(i[0]);
			}
		}
		assertEquals(new ArrayList<Integer>(), apart);
	}
}
