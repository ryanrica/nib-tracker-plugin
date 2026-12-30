package com.nibtracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.InventoryID;

/**
 * What a farm run from the website takes along, and where each thing is: with the player, in their bank, or in the Farming
 * Guild's seed vault, where many keep their seeds and saplings. RuneLite knows the bank and the vault once each has been
 * opened. Pure, so it can be tested.
 */
class RunBag
{
	/* Where something is. MAYBE_VAULT isn't in the bank, and the vault hasn't been opened to see. */
	enum Where
	{
		WITH_YOU("With you"), LEPRECHAUN("Tool leprechaun"), BANK("Bank"), VAULT("Seed vault"), MAYBE_VAULT("Seed vault?"), NOWHERE("Not found");

		final String label;

		Where(String label)
		{
			this.label = label;
		}
	}

	/** One thing to bring, as the panel lists it. */
	@EqualsAndHashCode
	@RequiredArgsConstructor
	static final class Row
	{
		final int item;
		final String name;
		final int count;
		final Where where;

		/** "3 mahogany saplings". */
		String words()
		{
			String n = name.toLowerCase(Locale.ROOT);
			return count > 1 ? count + " " + n + "s" : n.matches(".*(seed|spore)") ? n + "s" : n;
		}
	}

	private static final class Need
	{
		final int item;
		final String name;
		int count;
		/* How many have come into the bag since the run got to its first stop, and how many are there now. */
		int got, held;

		private Need(int item, String name)
		{
			this.item = item;
			this.name = name;
		}
	}

	/* The bank tab's rows from here on are for a later part of the run, after another visit to the bank. */
	private static final int LATER = 64;
	private static final String COINS = "Coins";
	private static final String PLANTED = "(?i).*(seed|sapling|spore|frag)";
	/* Kept by the tool leprechaun beside the patches, where RuneLite can't see them. */
	private static final List<String> TOOLS = Arrays.asList("Spade", "Rake", "Seed dibber", "Secateurs", "Magic secateurs", "Compost", "Supercompost", "Ultracompost");

	private final List<Need> needs = new ArrayList<>();
	/* An item and the others that do for it: its charges and doses. */
	private final IntFunction<Collection<Integer>> versions;
	private final IntFunction<String> name;
	private List<Row> rows = Collections.emptyList();

	/** {@code cells} is the run's bank tab: a square each for what doesn't stack. */
	RunBag(Map<Integer, Integer> cells, IntFunction<String> name, IntFunction<Collection<Integer>> versions)
	{
		this.versions = versions;
		this.name = name;
		cells.forEach((cell, item) -> {
			if (cell < LATER)
			{
				Need need = needs.stream().filter(n -> n.item == item).findFirst().orElse(null);
				if (need == null)
				{
					need = new Need(item, name.apply(item));
					needs.add(need);
				}
				need.count++;
			}
		});
	}

	/**
	 * Looks where everything is: {@code containers} has what each one held when RuneLite last saw it, by its InventoryID. Once
	 * the run has {@code begun} at a stop, what has been in the bag counts as brought, since planting uses it up. {@code guild}
	 * is whether the player can get to the vault.
	 */
	void look(Map<Integer, Map<Integer, Long>> containers, boolean begun, boolean guild)
	{
		rows = needs.stream().map(n -> {
			long held = in(containers, InventoryID.INV, n) + in(containers, InventoryID.WORN, n) + (n.name.equals(COINS) && axe(containers) ? 1 : 0);
			n.got = begun ? n.got + (int) Math.max(0, held - n.held) : (int) held;
			n.held = (int) held;
			return new Row(n.item, n.name, n.count, where(n, containers, guild));
		}).collect(Collectors.toList());
	}

	/* Whether they have an axe with them, which clears a grown tree as the gardener does for coins. */
	private boolean axe(Map<Integer, Map<Integer, Long>> containers)
	{
		return Stream.of(InventoryID.INV, InventoryID.WORN).flatMap(c -> containers.getOrDefault(c, Collections.emptyMap()).entrySet().stream())
			.anyMatch(e -> e.getValue() > 0 && name.apply(e.getKey()).endsWith(" axe"));
	}

	private Where where(Need n, Map<Integer, Map<Integer, Long>> containers, boolean guild)
	{
		int left = n.count - n.got;
		boolean bankSeen = containers.containsKey(InventoryID.BANK), vaultSeen = containers.containsKey(InventoryID.SEED_VAULT);
		if (left <= 0)
		{
			return Where.WITH_YOU;
		}
		if (in(containers, InventoryID.BANK, n) >= left)
		{
			return Where.BANK;
		}
		if (TOOLS.contains(n.name))
		{
			return Where.LEPRECHAUN;
		}
		if (n.name.matches(PLANTED))
		{
			return in(containers, InventoryID.SEED_VAULT, n) > 0 ? Where.VAULT : !bankSeen ? Where.BANK : vaultSeen || !guild ? Where.NOWHERE : Where.MAYBE_VAULT;
		}
		return bankSeen ? Where.NOWHERE : Where.BANK;
	}

	private long in(Map<Integer, Map<Integer, Long>> containers, int id, Need n)
	{
		Map<Integer, Long> has = containers.getOrDefault(id, Collections.emptyMap());
		return versions.apply(n.item).stream().mapToLong(v -> has.getOrDefault(v, 0L)).sum();
	}

	/** Everything to bring, in the bank tab's order. */
	List<Row> rows()
	{
		return rows;
	}

	/** The names of what isn't with the player yet. */
	List<String> missing()
	{
		return rows.stream().filter(r -> r.where.compareTo(Where.LEPRECHAUN) > 0).map(r -> r.name).collect(Collectors.toList());
	}

	/** The names of what's in the seed vault, or may be. */
	List<String> fetching()
	{
		return rows.stream().filter(r -> r.where == Where.VAULT || r.where == Where.MAYBE_VAULT).map(r -> r.name).collect(Collectors.toList());
	}

	/** What to take from the bank, in words, or null for nothing. */
	String bank()
	{
		long n = rows.stream().filter(r -> r.where == Where.BANK).count();
		return n == 0 ? null : "Bank first: take " + (n > 2 ? n + " things" : words(Where.BANK));
	}

	/** What to get from the seed vault, in words, or null for nothing. */
	String fetch()
	{
		String known = words(Where.VAULT), maybe = words(Where.MAYBE_VAULT);
		return known.isEmpty() ? maybe.isEmpty() ? null : "Not in your bank, so look in the Farming Guild's vault: " + maybe
			: "In the Farming Guild, take " + known + (maybe.isEmpty() ? "" : ", and look for " + maybe);
	}

	private String words(Where where)
	{
		return rows.stream().filter(r -> r.where == where).map(Row::words).collect(Collectors.joining(", "));
	}
}
