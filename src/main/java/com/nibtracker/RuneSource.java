package com.nibtracker;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** What gives the runes of an element without them in the bag: a charged tome or an elemental staff, worn, and the runes of two elements. */
final class RuneSource
{
	private static final Map<String, List<String>> PAIRS = Map.of("mist", Arrays.asList("air", "water"), "dust", Arrays.asList("air", "earth"), "smoke", Arrays.asList("air", "fire"),
		"mud", Arrays.asList("water", "earth"), "steam", Arrays.asList("water", "fire"), "lava", Arrays.asList("earth", "fire"));
	private static final Pattern TOME = Pattern.compile("tome of (fire|water|earth)"), STAFF = Pattern.compile("\\b(air|water|earth|fire|mist|dust|smoke|mud|steam|lava)\\b.*staff|staff of (air|water|earth|fire)"),
		WATER = Pattern.compile("kodai wand|(toxic )?staff of the dead|staff of (light|balance)"), RUNE = Pattern.compile("(\\w+) rune");

	private RuneSource()
	{
	}

	/** The runes that wearing it gives without end, by name. An empty tome gives none. */
	static List<String> worn(String name)
	{
		String n = name.toLowerCase(Locale.ROOT);
		Matcher tome = TOME.matcher(n), staff = STAFF.matcher(n);
		return tome.matches() ? runes(tome.group(1)) : WATER.matcher(n).lookingAt() ? runes("water") : staff.find() ? runes(staff.group(1) == null ? staff.group(2) : staff.group(1)) : Collections.emptyList();
	}

	/** The runes that a rune of two elements does for, by name; none for any other. */
	static List<String> held(String name)
	{
		Matcher rune = RUNE.matcher(name.toLowerCase(Locale.ROOT));
		return rune.matches() && PAIRS.containsKey(rune.group(1)) ? runes(rune.group(1)) : Collections.emptyList();
	}

	private static List<String> runes(String kind)
	{
		return PAIRS.getOrDefault(kind, Collections.singletonList(kind)).stream().map(k -> Character.toUpperCase(k.charAt(0)) + k.substring(1) + " rune").collect(Collectors.toList());
	}
}
