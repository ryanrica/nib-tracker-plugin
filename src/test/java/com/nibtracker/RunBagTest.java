package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import net.runelite.api.gameval.InventoryID;
import org.junit.Before;
import org.junit.Test;

/** What a farm run takes along: with the player, in the bank or in the seed vault. */
public class RunBagTest
{
	private static final int SPADE = 1, SAPLING = 2, SEED = 3, PENDANT = 4, WORN_PENDANT = 5, COINS = 6, AXE = 7;
	private static final Map<Integer, String> NAMES = Map.of(SPADE, "Spade", SAPLING, "Mahogany sapling", SEED, "Ranarr seed", PENDANT, "Digsite pendant (5)", COINS, "Coins", AXE, "Rune axe");

	private final Map<Integer, Map<Integer, Long>> containers = new HashMap<>();
	private RunBag bag;
	private boolean guild = true;

	@Before
	public void bag()
	{
		Map<Integer, Integer> cells = new LinkedHashMap<>();
		cells.put(0, PENDANT);
		cells.put(4, SPADE);
		cells.put(5, SAPLING);
		cells.put(6, SAPLING);
		cells.put(7, SAPLING);
		cells.put(12, SEED);
		cells.put(64, COINS); // for the part after this one
		bag = new RunBag(cells, NAMES::get, i -> i == PENDANT ? Arrays.asList(PENDANT, WORN_PENDANT) : Collections.singletonList(i));
	}

	private void has(int container, int item, long count)
	{
		containers.computeIfAbsent(container, c -> new HashMap<>()).put(item, count);
	}

	private String rows(boolean begun)
	{
		bag.look(containers, begun, guild);
		return bag.rows().stream().map(r -> r.words() + ": " + r.where.label).collect(Collectors.joining(", "));
	}

	@Test
	public void saysWhereEachThingIs()
	{
		assertEquals("digsite pendant (5): Bank, spade: Tool leprechaun, 3 mahogany saplings: Bank, ranarr seeds: Bank", rows(false)); // the bank hasn't been seen
		assertEquals("Bank first: take 3 things", bag.bank());
		has(InventoryID.WORN, WORN_PENDANT, 1);
		has(InventoryID.BANK, SEED, 40);
		assertEquals("digsite pendant (5): With you, spade: Tool leprechaun, 3 mahogany saplings: Seed vault?, ranarr seeds: Bank", rows(false));
		assertEquals("Not in your bank, so look in the Farming Guild's vault: 3 mahogany saplings", bag.fetch());
		assertEquals("Bank first: take ranarr seeds", bag.bank());
		assertEquals(Arrays.asList("Mahogany sapling", "Ranarr seed"), bag.missing());
		guild = false;
		assertEquals("Not found", bag(false, 2));
		guild = true;
		has(InventoryID.SEED_VAULT, SAPLING, 9);
		rows(false);
		assertEquals("In the Farming Guild, take 3 mahogany saplings", bag.fetch());
		containers.get(InventoryID.SEED_VAULT).clear();
		assertEquals("Not found", bag(false, 2));
		assertNull(bag.fetch());
	}

	private String bag(boolean begun, int row)
	{
		bag.look(containers, begun, guild);
		return bag.rows().get(row).where.label;
	}

	@Test
	public void whatWasPlantedOnTheRunIsntMissing()
	{
		has(InventoryID.BANK, SEED, 0);
		has(InventoryID.SEED_VAULT, SAPLING, 9);
		has(InventoryID.INV, SAPLING, 2);
		assertEquals("Seed vault", bag(false, 2));
		assertEquals("Seed vault", bag(true, 2));
		has(InventoryID.INV, SAPLING, 0);
		assertEquals("Seed vault", bag(true, 2));
		has(InventoryID.INV, SAPLING, 1);
		assertEquals("With you", bag(true, 2));
		has(InventoryID.INV, SAPLING, 0);
		assertEquals("With you", bag(true, 2));
	}

	@Test
	public void anAxeDoesForTheCoins()
	{
		bag = new RunBag(Collections.singletonMap(4, COINS), NAMES::get, Collections::singletonList);
		has(InventoryID.BANK, COINS, 5000);
		assertEquals("Bank", bag(false, 0));
		has(InventoryID.INV, AXE, 1);
		assertEquals("With you", bag(false, 0));
	}
}
