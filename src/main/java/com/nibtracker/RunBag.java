package com.nibtracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import net.runelite.api.gameval.InventoryID;

/**
 * What a farm run from the website takes along, and where each thing is: with the player, in their bank, or in the Farming
 * Guild's seed vault, where many keep their seeds and saplings. RuneLite knows the bank and the vault once each has been
 * opened. A run that goes back to the bank on the way has a bag for each part. Pure, so it can be tested.
 */
class RunBag
{
	/* Where something is. From BANK on it's missing; MAYBE_VAULT isn't in the bank, and the vault hasn't been opened to see. */
	enum Where
	{
		WITH_YOU("With you"), LEPRECHAUN("Tool leprechaun"), OPTIONAL("If you like"), BANK("Bank"), VAULT("Seed vault"), MAYBE_VAULT("Seed vault?"), NOWHERE("Not found");

		final String label;

		Where(String label)
		{
			this.label = label;
		}
	}

	/** In the bag or worn, in the rune pouch, only a reminder of something the run can do without, or a rune the pouch has no room for. In the order the website numbers them. */
	enum Kind
	{
		BAG, RUNE, REMINDER, LOOSE
	}

	/** So many of an item, as the website sends it. */
	@RequiredArgsConstructor
	static final class Thing
	{
		final int item;
		final int count;
		final Kind kind;
	}

	/** A spell the run casts, and the items it uses: its runes, and the tome or staff that gives one. */
	@RequiredArgsConstructor
	static final class Cast
	{
		final String name;
		final List<Integer> items;
	}

	/** A spell of the run: beside which runes it's named, and whether everything for it is with the player. */
	@EqualsAndHashCode
	@RequiredArgsConstructor
	static final class Spell
	{
		final String name;
		/* Whether it uses a rune the pouch has no room for. */
		final boolean loose;
		final boolean ready;
	}

	/** What to take for some parts of the run, by their names; for all of it when none is named. */
	@RequiredArgsConstructor
	static final class Pack
	{
		final List<String> parts;
		final List<Thing> things;
		final List<Cast> casts;
	}

	/** One thing to bring, as the panel lists it. */
	@EqualsAndHashCode
	@RequiredArgsConstructor
	static final class Row
	{
		final int item;
		final String name;
		final Kind kind;
		final int count;
		final Where where;
		/* How many are still to come: from the bank, from the vault, and from nowhere that RuneLite has seen. */
		final int take, fetch, lost;

		boolean missing()
		{
			return where.compareTo(Where.BANK) >= 0;
		}

		/** How many to get where it is now, or all of them once it's with the player. */
		int now()
		{
			return where == Where.BANK ? take : where == Where.VAULT || where == Where.MAYBE_VAULT ? fetch : where == Where.NOWHERE ? lost : count;
		}
	}

	private static final class Need
	{
		final Thing of;
		final String name;
		/* How many have come into the bag since the run got to its first stop, and how many are there now. */
		int got, held;

		private Need(Thing of, String name)
		{
			this.of = of;
			this.name = name;
		}
	}

	/** What's in the rune pouch, beside what RuneLite's InventoryIDs name. */
	static final int POUCH = -1;
	/* The bank tab's rows from here on are for a later part of the run, after another visit to the bank. */
	private static final int LATER = 64;
	/* How many things a line names before it counts the rest. */
	private static final int NAMED = 4;
	private static final String COINS = "Coins";
	private static final Pattern PLANTED = Pattern.compile("(?i).*(seed|sapling|spore|frag)");
	/* Names that are the same for one and for many. */
	private static final Pattern SAME = Pattern.compile(".*(s|compost|\\))");
	/* The leprechaun beside every patch keeps these, so nobody brings them. */
	private static final List<String> LEFT_THERE = Arrays.asList("Rake", "Seed dibber");
	/* Kept by the tool leprechaun beside the patches, where RuneLite can't see them. */
	private static final List<String> TOOLS = Arrays.asList("Spade", "Rake", "Seed dibber", "Secateurs", "Magic secateurs", "Compost", "Supercompost", "Ultracompost");

	/* The parts of the run it's for; none for all of it. */
	final List<String> parts;
	private final List<Need> needs;
	private final List<Cast> casts;
	/* An item and the others that do for it, by the charges and doses they have left. */
	private final IntFunction<Collection<Integer>> versions;
	private final IntFunction<String> name;
	private List<Row> rows = Collections.emptyList();
	private boolean vaultSeen;

	RunBag(Pack pack, IntFunction<String> name, IntFunction<Collection<Integer>> versions)
	{
		this.versions = versions;
		this.name = name;
		parts = pack.parts;
		casts = pack.casts;
		needs = pack.things.stream().map(t -> new Need(t, name.apply(t.item))).collect(Collectors.toList());
	}

	/** The run's bag from its bank tab alone, a square each for what doesn't stack, when the website didn't say how many of each. */
	static Pack pack(Map<Integer, Integer> cells, IntFunction<String> name)
	{
		Map<Integer, Integer> counts = new LinkedHashMap<>();
		cells.forEach((cell, item) -> counts.merge(item, cell < LATER ? 1 : 0, Integer::sum));
		return new Pack(Collections.emptyList(), counts.entrySet().stream().filter(e -> e.getValue() > 0)
			.map(e -> new Thing(e.getKey(), e.getValue(), LEFT_THERE.contains(name.apply(e.getKey())) ? Kind.REMINDER : Kind.BAG)).collect(Collectors.toList()), Collections.emptyList());
	}

	/**
	 * Looks where everything is: {@code containers} has what each one held when RuneLite last saw it, by its InventoryID. Once
	 * the run has {@code begun} at a stop, what has been in the bag counts as brought, since planting uses it up. {@code guild}
	 * is whether the player can get to the vault.
	 */
	void look(Map<Integer, Map<Integer, Long>> containers, boolean begun, boolean guild)
	{
		vaultSeen = containers.containsKey(InventoryID.SEED_VAULT);
		List<String> given = names(containers, InventoryID.WORN).flatMap(e -> RuneSource.worn(name.apply(e.getKey())).stream()).collect(Collectors.toList());
		rows = needs.stream().map(n -> {
			long held = n.name.equals(COINS) && axe(containers) || given.contains(n.name) ? n.of.count
				: inPairs(containers, n) + in(containers, InventoryID.INV, n) + in(containers, InventoryID.WORN, n) + in(containers, POUCH, n);
			int has = (int) Math.min(Integer.MAX_VALUE, held);
			n.got = begun ? n.got + Math.max(0, has - n.held) : has;
			n.held = has;
			return row(n, containers, guild);
		}).collect(Collectors.toList());
	}

	/* Whether they have an axe with them, which clears a grown tree as the gardener does for coins. */
	private boolean axe(Map<Integer, Map<Integer, Long>> containers)
	{
		return names(containers, InventoryID.INV, InventoryID.WORN).anyMatch(e -> name.apply(e.getKey()).endsWith(" axe"));
	}

	private static Stream<Map.Entry<Integer, Long>> names(Map<Integer, Map<Integer, Long>> containers, Integer... in)
	{
		return Stream.of(in).flatMap(c -> containers.getOrDefault(c, Collections.emptyMap()).entrySet().stream()).filter(e -> e.getValue() > 0);
	}

	/* How many runes of two elements they have with them, which do for this one. */
	private long inPairs(Map<Integer, Map<Integer, Long>> containers, Need n)
	{
		return !n.name.endsWith(" rune") ? 0 : names(containers, InventoryID.INV, POUCH).filter(e -> RuneSource.held(name.apply(e.getKey())).contains(n.name)).mapToLong(Map.Entry::getValue).sum();
	}

	private Row row(Need n, Map<Integer, Map<Integer, Long>> containers, boolean guild)
	{
		int left = Math.max(0, n.of.count - n.got);
		boolean tool = TOOLS.contains(n.name), seeds = PLANTED.matcher(n.name).matches();
		if (left == 0 || n.of.kind == Kind.REMINDER)
		{
			return row(n, containers, left == 0 ? Where.WITH_YOU : tool ? Where.LEPRECHAUN : Where.OPTIONAL, 0, 0, 0);
		}
		int vault = seeds ? (int) Math.min(left, in(containers, InventoryID.SEED_VAULT, n)) : 0;
		if (!containers.containsKey(InventoryID.BANK))
		{
			return tool ? row(n, containers, Where.LEPRECHAUN, 0, 0, 0) : vault == left ? row(n, containers, Where.VAULT, 0, left, 0) : row(n, containers, Where.BANK, left, 0, 0);
		}
		int take = (int) Math.min(left, in(containers, InventoryID.BANK, n)), rest = left - take;
		int fetch = vaultSeen ? Math.min(rest, vault) : seeds && guild ? rest : 0;
		Where where = take > 0 ? Where.BANK : tool ? Where.LEPRECHAUN : fetch == 0 ? Where.NOWHERE : vaultSeen ? Where.VAULT : Where.MAYBE_VAULT;
		return row(n, containers, where, take, fetch, tool ? 0 : rest - fetch);
	}

	/* Named as the version the player has there: a digsite pendant (4) once the (5) the website knew of has been used. */
	private Row row(Need n, Map<Integer, Map<Integer, Long>> containers, Where where, int take, int fetch, int lost)
	{
		Stream<Integer> at = where == Where.WITH_YOU ? Stream.of(InventoryID.INV, InventoryID.WORN) : Stream.of(InventoryID.BANK);
		int item = at.map(c -> containers.getOrDefault(c, Collections.emptyMap())).flatMap(has -> versions.apply(n.of.item).stream().filter(v -> has.getOrDefault(v, 0L) > 0)).findFirst().orElse(n.of.item);
		return new Row(item, item == n.of.item ? n.name : name.apply(item), n.of.kind, n.of.count, where, take, fetch, lost);
	}

	private long in(Map<Integer, Map<Integer, Long>> containers, int id, Need n)
	{
		Map<Integer, Long> has = containers.getOrDefault(id, Collections.emptyMap());
		return versions.apply(n.of.item).stream().mapToLong(v -> has.getOrDefault(v, 0L)).sum();
	}

	/** Everything to bring, in the order it was sent. */
	List<Row> rows()
	{
		return rows;
	}

	/** The spells the run casts, in the order they come. */
	List<Spell> spells()
	{
		return casts.stream().map(c -> {
			List<Row> uses = IntStream.range(0, needs.size()).filter(i -> c.items.contains(needs.get(i).of.item)).mapToObj(rows::get).collect(Collectors.toList());
			return new Spell(c.name, uses.stream().anyMatch(r -> r.kind == Kind.LOOSE), uses.stream().noneMatch(Row::missing));
		}).collect(Collectors.toList());
	}

	/** The names of what isn't with the player yet. */
	List<String> missing()
	{
		return rows.stream().filter(Row::missing).map(r -> r.name).collect(Collectors.toList());
	}

	/** Whether the player has brought what a gardener asks for. */
	boolean pays()
	{
		return rows.stream().anyMatch(r -> r.kind == Kind.REMINDER && r.where == Where.WITH_YOU && !TOOLS.contains(r.name));
	}

	/** What to take from the bank, in words, or null for nothing. */
	String bank()
	{
		List<String> take = rows.stream().filter(r -> r.where == Where.BANK && r.kind != Kind.RUNE).map(r -> words(r.name, r.take)).collect(Collectors.toList());
		if (rows.stream().anyMatch(r -> r.where == Where.BANK && r.kind == Kind.RUNE))
		{
			take.add(0, "runes for your pouch");
		}
		int n = take.size(), named = n > NAMED ? NAMED - 1 : n;
		return n == 0 ? null : "Bank first: take " + String.join(", ", take.subList(0, named)) + (n > named ? " and " + (n - named) + " more" : "");
	}

	/** What to get from the seed vault, in words, or null for nothing. */
	String fetch()
	{
		String what = rows.stream().filter(r -> r.fetch > 0).map(r -> words(r.name, r.fetch)).collect(Collectors.joining(", "));
		return what.isEmpty() ? null : (vaultSeen ? "In the Farming Guild, take " : "Not in your bank, so look in the Farming Guild's vault: ") + what;
	}

	/** "3 mahogany saplings". */
	static String words(String name, int count)
	{
		String n = name.toLowerCase(Locale.ROOT);
		return count == 1 ? n : count + " " + n + (SAME.matcher(n).matches() ? "" : "s");
	}
}
