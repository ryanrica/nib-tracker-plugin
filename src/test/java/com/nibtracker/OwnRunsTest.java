package com.nibtracker;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

/** The farm runs a player puts together in the panel, as they're saved beside the favourites. */
public class OwnRunsTest
{
	private Map<String, Set<String>> lists = new LinkedHashMap<>();

	private String save(String id, String name, String... patches)
	{
		String saved = OwnRuns.save(lists, id, name, Arrays.asList(patches));
		lists = Favourites.parse(Favourites.write(lists)); // as RuneLite keeps them
		return saved;
	}

	@Test
	public void keepsItsNameAndPatchesAndTheFavouritesBesideIt()
	{
		lists.put("Farming", Collections.singleton("Ardougne||herb"));
		assertEquals("mine:1", save(null, "Trees: and bird houses", "Lumbridge||tree", "Fossil Island|Meadow North|birdhouse"));
		List<Routines.Run> runs = OwnRuns.of(lists);
		assertEquals(1, runs.size());
		assertEquals("mine:1", runs.get(0).id);
		assertEquals("Trees: and bird houses", runs.get(0).name);
		assertArrayEquals(new String[]{"Lumbridge", "tree", ""}, runs.get(0).patches.get(0));
		assertArrayEquals(new String[]{"Fossil Island", "birdhouse", "Meadow North"}, runs.get(0).patches.get(1));
		assertEquals(Collections.singleton("Ardougne||herb"), lists.get("Farming"));
	}

	@Test
	public void savingAgainReplacesOnlyThatOne()
	{
		String first = save(null, "Herbs", "Catherby||herb"), second = save(null, "Trees", "Lumbridge||tree");
		assertEquals("mine:2", second);
		save(first, "Two herbs", "Catherby||herb", "Ardougne||herb");
		assertEquals(2, OwnRuns.of(lists).size());
		assertTrue(OwnRuns.of(lists).stream().anyMatch(r -> r.id.equals(first) && r.name.equals("Two herbs") && r.patches.size() == 2));
	}

	@Test
	public void deletingForgetsWhatWasPickedForItToo()
	{
		String first = save(null, "Herbs", "Catherby||herb"), second = save(null, "Trees", "Lumbridge||tree");
		lists.put(Favourites.HIDDEN_RUNS, new LinkedHashSet<>(Arrays.asList(first, "tree")));
		OwnRuns.delete(lists, first);
		assertEquals(second, OwnRuns.of(lists).get(0).id);
		assertEquals(Collections.singleton("tree"), lists.get(Favourites.HIDDEN_RUNS));
	}

	@Test
	public void aNameCantBreakTheListOrColourTheChat()
	{
		save(null, "<col=ff0000>My\nvery own and rather long herb run", "Catherby||herb");
		String name = OwnRuns.of(lists).get(0).name;
		assertEquals("col ff0000 My very own and rat", name);
		assertEquals(OwnRuns.MAX_NAME, name.length());
	}
}
