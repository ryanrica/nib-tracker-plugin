package com.nibtracker;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemVariationMapping;

/**
 * The versions of an item that do for the one the website sent: itself, then the others by the charges or doses they have
 * left, the most first. A used digsite pendant (4) does for a (5); an empty amulet of glory doesn't do for one with charges.
 * Client thread only.
 */
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
class ItemVersions
{
	private static final Pattern LEFT = Pattern.compile("\\([a-z]?(\\d+)\\)$");
	private static final Pattern EMPTY = Pattern.compile("(?i)\\((uncharged|inert|empty|inactive|broken|u)\\)$");
	/* More than any item holds: these never run out. */
	private static final int ETERNAL = 1000;

	private final ItemManager itemManager;
	private final Map<Integer, List<Integer>> kept = new HashMap<>();

	List<Integer> of(int item)
	{
		return kept.computeIfAbsent(item, i -> of(i, ItemVariationMapping.getVariations(ItemVariationMapping.map(i)), this::name));
	}

	String name(int item)
	{
		return itemManager.getItemComposition(item).getMembersName();
	}

	static List<Integer> of(int item, Collection<Integer> all, IntFunction<String> name)
	{
		boolean numbered = all.stream().anyMatch(v -> LEFT.matcher(name.apply(v)).find());
		Map<Integer, Integer> left = new HashMap<>();
		all.forEach(v -> left.put(v, left(name.apply(v), numbered)));
		boolean charged = left.getOrDefault(item, 1) > 0;
		return all.stream().filter(v -> !charged || left.get(v) > 0).sorted(Comparator.comparing((Integer v) -> v != item).thenComparing(v -> -left.get(v))).collect(Collectors.toList());
	}

	/* A plain name is the empty one where the others carry a number, and as good as the rest where none does. */
	private static int left(String name, boolean numbered)
	{
		Matcher m = LEFT.matcher(name);
		return m.find() ? Integer.parseInt(m.group(1)) : name.toLowerCase().contains("eternal") ? ETERNAL : numbered || EMPTY.matcher(name).find() ? 0 : 1;
	}
}
