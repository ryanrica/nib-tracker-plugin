package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collection;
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
	private static final int SPADE = 1, SAPLING = 2, SEED = 3, PENDANT = 4, WORN_PENDANT = 5, COINS = 6, AXE = 7, RAKE = 8, COMPOST = 9, LAW = 10, HOPS = 11, LOGS = 12, FIRE = 13, AIR = 14, TOME = 15, SMOKE = 16;
	private static final Map<Integer, String> NAMES = Map.ofEntries(Map.entry(SPADE, "Spade"), Map.entry(SAPLING, "Mahogany sapling"), Map.entry(SEED, "Ranarr seed"),
		Map.entry(PENDANT, "Digsite pendant (5)"), Map.entry(COINS, "Coins"), Map.entry(AXE, "Rune axe"), Map.entry(RAKE, "Rake"), Map.entry(COMPOST, "Ultracompost"), Map.entry(LAW, "Law rune"),
		Map.entry(WORN_PENDANT, "Digsite pendant (4)"), Map.entry(HOPS, "Yanillian hops"), Map.entry(LOGS, "Magic logs"),
		Map.entry(FIRE, "Fire rune"), Map.entry(AIR, "Air rune"), Map.entry(TOME, "Tome of fire"), Map.entry(SMOKE, "Smoke rune"));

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
		cells.put(13, RAKE);
		cells.put(64, COINS); // for the part after this one
		bag = new RunBag(RunBag.pack(cells, NAMES::get), NAMES::get, RunBagTest::versions);
	}

	private static Collection<Integer> versions(int i)
	{
		return i == PENDANT ? Arrays.asList(PENDANT, WORN_PENDANT) : Collections.singletonList(i);
	}

	private void pack(RunBag.Thing... things)
	{
		bag = new RunBag(new RunBag.Pack(Collections.emptyList(), Arrays.asList(things), Collections.emptyList()), NAMES::get, RunBagTest::versions);
	}

	private static RunBag.Thing thing(int item, int count)
	{
		return new RunBag.Thing(item, count, RunBag.Kind.BAG);
	}

	private void has(int container, int item, long count)
	{
		containers.computeIfAbsent(container, c -> new HashMap<>()).put(item, count);
	}

	private String rows(boolean begun)
	{
		bag.look(containers, begun, guild);
		return bag.rows().stream().map(r -> RunBag.words(r.name, r.now()) + ": " + r.where.label).collect(Collectors.joining(", "));
	}

	@Test
	public void saysWhereEachThingIs()
	{
		assertEquals("digsite pendant (5): Bank, spade: Tool leprechaun, 3 mahogany saplings: Bank, ranarr seed: Bank, rake: Tool leprechaun", rows(false)); // the bank hasn't been seen
		assertEquals("Bank first: take digsite pendant (5), 3 mahogany saplings, ranarr seed", bag.bank());
		has(InventoryID.WORN, WORN_PENDANT, 1);
		has(InventoryID.BANK, SEED, 40);
		assertEquals("digsite pendant (4): With you, spade: Tool leprechaun, 3 mahogany saplings: Seed vault?, ranarr seed: Bank, rake: Tool leprechaun", rows(false));
		assertEquals("Not in your bank, so look in the Farming Guild's vault: 3 mahogany saplings", bag.fetch());
		assertEquals("Bank first: take ranarr seed", bag.bank());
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

	@Test
	public void aUsedPendantIsNamedWhereverItIs()
	{
		pack(thing(PENDANT, 1));
		has(InventoryID.BANK, WORN_PENDANT, 1);
		assertEquals("digsite pendant (4): Bank", rows(false));
		assertEquals("Bank first: take digsite pendant (4)", bag.bank());
		assertEquals(WORN_PENDANT, bag.rows().get(0).item);
		has(InventoryID.BANK, PENDANT, 1);
		assertEquals("digsite pendant (5): Bank", rows(false));
		has(InventoryID.WORN, WORN_PENDANT, 1);
		assertEquals("digsite pendant (4): With you", rows(false));
		containers.clear();
		has(InventoryID.BANK, SPADE, 1);
		assertEquals("digsite pendant (5): Not found", rows(false));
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
		pack(thing(COINS, 600));
		has(InventoryID.BANK, COINS, 5000);
		assertEquals("Bank", bag(false, 0));
		has(InventoryID.INV, AXE, 1);
		assertEquals("With you", bag(false, 0));
	}

	@Test
	public void whatTheLeprechaunKeepsOrIsOptionalIsNeverMissing()
	{
		pack(thing(SPADE, 1), new RunBag.Thing(RAKE, 1, RunBag.Kind.REMINDER), new RunBag.Thing(HOPS, 10, RunBag.Kind.REMINDER));
		has(InventoryID.BANK, RAKE, 1);
		has(InventoryID.BANK, HOPS, 50);
		has(InventoryID.INV, SPADE, 1);
		assertEquals("spade: With you, rake: Tool leprechaun, 10 yanillian hops: If you like", rows(false));
		assertNull(bag.bank());
		assertEquals(Collections.emptyList(), bag.missing());
		assertFalse(bag.pays());
		has(InventoryID.INV, HOPS, 10);
		rows(false);
		assertTrue(bag.pays());
	}

	@Test
	public void saysHowManyAndNamesTheFirstFew()
	{
		pack(thing(COMPOST, 7), thing(SPADE, 1), thing(LOGS, 4), thing(SAPLING, 3), thing(SEED, 9), new RunBag.Thing(LAW, 5, RunBag.Kind.RUNE));
		for (int i : new int[]{COMPOST, SPADE, LOGS, SAPLING, SEED, LAW})
		{
			has(InventoryID.BANK, i, 400);
		}
		rows(false);
		assertEquals("Bank first: take runes for your pouch, 7 ultracompost, spade and 3 more", bag.bank());
		has(InventoryID.INV, COMPOST, 5);
		has(InventoryID.INV, SPADE, 1);
		has(InventoryID.INV, LOGS, 4);
		has(InventoryID.WORN, SAPLING, 3);
		has(InventoryID.INV, SEED, 9);
		has(RunBag.POUCH, LAW, 3);
		assertEquals("2 ultracompost: Bank, spade: With you, 4 magic logs: With you, 3 mahogany saplings: With you, 9 ranarr seeds: With you, 2 law runes: Bank", rows(false));
		assertEquals("Bank first: take runes for your pouch, 2 ultracompost", bag.bank());
		has(RunBag.POUCH, LAW, 2);
		has(InventoryID.INV, LAW, 3);
		has(InventoryID.INV, COMPOST, 7);
		rows(false);
		assertNull(bag.bank());
	}

	private String spells()
	{
		bag.look(containers, false, guild);
		return bag.spells().stream().map(s -> s.name + (s.loose ? " loose" : "") + (s.ready ? " ready" : "")).collect(Collectors.joining(", "));
	}

	@Test
	public void aWornTomeOrRunesOfTwoElementsDoForARune()
	{
		pack(new RunBag.Thing(FIRE, 5, RunBag.Kind.RUNE), new RunBag.Thing(AIR, 5, RunBag.Kind.RUNE));
		has(InventoryID.BANK, FIRE, 900);
		has(InventoryID.BANK, AIR, 900);
		has(InventoryID.INV, TOME, 1);
		assertEquals("5 fire runes: Bank, 5 air runes: Bank", rows(false));
		has(InventoryID.WORN, TOME, 1);
		assertEquals("5 fire runes: With you, 5 air runes: Bank", rows(false));
		containers.remove(InventoryID.WORN);
		has(RunBag.POUCH, SMOKE, 2);
		has(InventoryID.INV, AIR, 1);
		assertEquals("3 fire runes: Bank, 2 air runes: Bank", rows(false));
		has(InventoryID.INV, SMOKE, 3);
		assertEquals("5 fire runes: With you, 5 air runes: With you", rows(false));
	}

	@Test
	public void aSpellIsReadyOnceAllItUsesIsWithThem()
	{
		bag = new RunBag(new RunBag.Pack(Collections.emptyList(), Arrays.asList(thing(TOME, 1), new RunBag.Thing(LAW, 2, RunBag.Kind.RUNE), new RunBag.Thing(AIR, 3, RunBag.Kind.LOOSE)),
			Arrays.asList(new RunBag.Cast("House", Arrays.asList(LAW, TOME)), new RunBag.Cast("Falador", Arrays.asList(LAW, AIR)))), NAMES::get, RunBagTest::versions);
		for (int i : new int[]{TOME, LAW, AIR})
		{
			has(InventoryID.BANK, i, 90);
		}
		assertEquals("House, Falador loose", spells());
		has(RunBag.POUCH, LAW, 2);
		assertEquals("House, Falador loose", spells());
		has(InventoryID.WORN, TOME, 1);
		assertEquals("House ready, Falador loose", spells());
		has(InventoryID.INV, AIR, 3);
		assertEquals("House ready, Falador loose ready", spells());
	}

	@Test
	public void takesWhatThereIsAndGetsTheRestElsewhere()
	{
		pack(thing(SEED, 10), thing(LOGS, 4));
		has(InventoryID.BANK, SEED, 3);
		has(InventoryID.SEED_VAULT, SEED, 4);
		has(InventoryID.BANK, LOGS, 1);
		assertEquals("3 ranarr seeds: Bank, magic logs: Bank", rows(false));
		assertEquals("In the Farming Guild, take 4 ranarr seeds", bag.fetch());
		has(InventoryID.BANK, SEED, 0);
		has(InventoryID.BANK, LOGS, 0);
		has(InventoryID.INV, SEED, 3);
		has(InventoryID.INV, LOGS, 1);
		assertEquals("4 ranarr seeds: Seed vault, 3 magic logs: Not found", rows(false));
		has(InventoryID.SEED_VAULT, SEED, 0);
		has(InventoryID.INV, SEED, 7);
		assertEquals("3 ranarr seeds: Not found, 3 magic logs: Not found", rows(false));
		assertNull(bag.bank());
		assertNull(bag.fetch());
	}

	@Test
	public void compostThatIsntBankedIsWithTheLeprechaun()
	{
		pack(thing(COMPOST, 7));
		has(InventoryID.BANK, COMPOST, 2);
		assertEquals("2 ultracompost: Bank", rows(false));
		has(InventoryID.BANK, COMPOST, 0);
		has(InventoryID.INV, COMPOST, 2);
		assertEquals("7 ultracompost: Tool leprechaun", rows(false));
	}
}
