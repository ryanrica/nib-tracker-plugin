package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import com.google.gson.JsonParser;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Test;

public class PatchGroupsTest
{
	private static final long NOW = 1_000_000_000L;
	private static final long MIN = 60_000L;

	private static Routines.Patch patch(String run, String kind, String label, String state, long readyAt)
	{
		Routines.Patch p = new Routines.Patch("Catherby", label, label, label, 0, readyAt, "ready".equals(state));
		p.run = run;
		p.kind = kind;
		p.kindLabel = label;
		p.state = state;
		return p;
	}

	private static String names(List<PatchGroups.Group> gs)
	{
		return gs.stream().map(g -> g.name + " " + (g.ready > 0 ? g.ready + "/" + g.total : g.wait)).collect(Collectors.joining("; "));
	}

	@Test
	public void patchesDoneTogetherAreOneRunReadyOnesFirst()
	{
		assertEquals("Herbs, allotments and flowers 2/3; Bird houses 5m; Trees 22m", names(PatchGroups.of(Arrays.asList(
			patch("tree", "tree", "Trees", "growing", NOW + 22 * MIN),
			patch("herb", "allotment", "Allotments", "ready", 0),
			patch("herb", "herb", "Herbs", "growing", NOW + 40 * MIN),
			patch("herb", "flower", "Flowers", "ready", 0),
			patch("birdhouse", "birdhouse", "Bird houses", "growing", NOW + 5 * MIN)), NOW)));
	}

	@Test
	public void aRunWithNothingPlantedIsLeftOutAndCompostNeverCounts()
	{
		assertTrue(PatchGroups.of(Arrays.asList(
			patch("tree", "tree", "Trees", "empty", 0),
			patch("herb", "compost", "Compost", "ready", 0)), NOW).isEmpty());
	}

	@Test
	public void saysOnceWhenAWholeRunIsReadyAgain()
	{
		Map<String, Boolean> was = new HashMap<>();
		List<Routines.Patch> farm = Arrays.asList(patch("hardwood", "hardwood", "Hardwoods", "growing", NOW + MIN), patch("hardwood", "hardwood", "Hardwoods", "growing", NOW + 2 * MIN),
			patch("herb", "herb", "Herbs", "ready", 0));
		assertEquals("", names(PatchGroups.justReady(PatchGroups.of(farm, NOW), was))); // the herbs were ready when they logged in
		assertEquals("", names(PatchGroups.justReady(PatchGroups.of(farm, NOW + MIN), was)));
		assertEquals("Hardwoods 2/2", names(PatchGroups.justReady(PatchGroups.of(farm, NOW + 2 * MIN), was)));
		assertEquals("", names(PatchGroups.justReady(PatchGroups.of(farm, NOW + 3 * MIN), was)));
	}

	@Test
	public void aHiddenRunsPatchesArentCounted()
	{
		List<Routines.Patch> farm = Arrays.asList(
			patch("tree", "tree", "Trees", "ready", 0),
			patch("herb", "herb", "Herbs", "ready", 0),
			patch("birdhouse", "birdhouse", "Bird houses", "ready", 0));
		List<PatchGroups.Group> runs = PatchGroups.of(farm, NOW);
		assertEquals(farm, PatchGroups.without(farm, runs, Collections.emptySet()));
		assertEquals(farm.subList(0, 2), PatchGroups.without(farm, runs, Collections.singleton("birdhouse")));
	}

	@Test
	public void whatNeedsYouIsCounted()
	{
		PatchGroups.Group g = PatchGroups.of(Arrays.asList(
			patch("herb", "herb", "Herbs", "diseased", 0),
			patch("herb", "herb", "Herbs", "dead", 0),
			patch("herb", "herb", "Herbs", "growing", NOW + MIN)), NOW).get(0);
		assertEquals(2, g.attention);
		assertEquals(0, g.ready);
		assertEquals("1m", g.wait);
	}

	@Test
	public void aFeedWithoutRunsGroupsByKind()
	{
		assertEquals("herb", PatchGroups.key(patch("", "herb", "Herbs", "ready", 0)));
		assertEquals("Herbs 1/1", names(PatchGroups.of(Collections.singletonList(patch("", "herb", "Herbs", "ready", 0)), NOW)));
	}

	@Test
	public void savedRunsComeWithWhatIsInNoneOfThem()
	{
		List<Routines.Run> saved = Routines.runs(new JsonParser().parse("[{'id':'Nib/r1','name':'Morning','at':[{'r':'Catherby','k':'tree'},{'r':'Catherby','k':'herb'}]},"
			+ "{'id':'Nib/r2','name':'Vines','at':[{'r':'Hosidius','k':'grape'}]},{'id':'Nib/r3','name':'Nothing','at':[]}]"));
		List<PatchGroups.Group> all = PatchGroups.of(Arrays.asList(
			patch("tree", "tree", "Trees", "growing", NOW + 22 * MIN),
			patch("herb", "herb", "Herbs", "ready", 0),
			patch("herb", "allotment", "Allotments", "ready", 0)), saved, Collections.emptySet(), NOW);
		assertEquals("Allotments 1/1; Morning 1/2; Vines ", names(all));
		assertEquals(Arrays.asList(false, true, true), all.stream().map(g -> g.saved).collect(Collectors.toList()));
		assertEquals(2, all.get(1).patches.size());
	}

	@Test
	public void anOwnRunCountsAsOneAndGivesItsPatchesBackWhenItsHidden()
	{
		List<Routines.Patch> farm = Arrays.asList(
			patch("tree", "tree", "Trees", "ready", 0),
			patch("birdhouse", "birdhouse", "Bird houses", "growing", NOW + 5 * MIN),
			patch("herb", "herb", "Herbs", "growing", NOW + MIN));
		List<Routines.Run> own = Collections.singletonList(new Routines.Run("mine:1", "Trees and bird houses", Arrays.asList(
			new String[]{"Catherby", "tree", "Trees"}, new String[]{"Catherby", "birdhouse", "Bird houses"}, new String[]{"Lumbridge", "tree", ""})));
		List<PatchGroups.Group> all = PatchGroups.of(farm, own, Collections.emptySet(), NOW);
		assertEquals("Trees and bird houses 1/2; Herbs 1m", names(all));
		assertEquals(3, all.get(0).patches.size());
		assertEquals(false, all.get(0).saved);
		assertEquals("Trees 1/1; Trees and bird houses 1/2; Herbs 1m; Bird houses 5m",
			names(PatchGroups.of(farm, own, Collections.singleton("mine:1"), NOW)));
	}
}
