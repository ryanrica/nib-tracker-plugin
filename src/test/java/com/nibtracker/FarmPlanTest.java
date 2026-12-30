package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.Test;

/** The way round any patches the player picks. */
public class FarmPlanTest
{
	private static final long NOW = 1_000_000L;
	private final FarmPlan plan = FarmPlan.load(new Gson());
	private final List<Routines.Patch> farm = new ArrayList<>();

	private String patch(String region, String kind, String state, int stop, String travel)
	{
		Routines.Patch p = new Routines.Patch(region, "", kind, kind, 0, "growing".equals(state) ? NOW + 1 : 0, "ready".equals(state));
		p.kind = kind;
		p.kindLabel = kind;
		p.state = state;
		p.stop = stop;
		p.travel = travel;
		farm.add(p);
		return p.id();
	}

	private String order(Collection<String> ids)
	{
		return plan.stops(ids, farm).stream().map(s -> s.name + " " + s.ids.size()).collect(Collectors.joining(", "));
	}

	@Test
	public void treesAndBirdHousesAreOneRouteInTheWebsitesOrder()
	{
		List<String> ids = all().stream().filter(p -> FarmPlan.BIRD_HOUSE.equals(p.kind)).map(Routines.Patch::id).collect(Collectors.toList());
		assertEquals(4, ids.size());
		patch("Fossil Island", "birdhouse", "ready", 3, "Digsite pendant");
		ids.add(patch("Taverley", "tree", "ready", 9, "Falador Teleport"));
		ids.add(patch("Lumbridge", "tree", "growing", 1, "Lumbridge Teleport"));
		String order = order(ids);
		assertTrue(order, order.endsWith(", Lumbridge 1, Taverley 1"));
		assertTrue(order, order.startsWith("Verdant Valley 2, Mushroom Meadow (north) 1, Mushroom Meadow (south) 1"));
		assertEquals(5, plan.stops(ids, farm).size());
		SentRun run = plan.run("Trees and bird houses", ids, farm, NOW);
		assertEquals("0 of 5 done", run.count());
		assertEquals("", run.id);
		run.trim(farm, NOW);
		assertEquals("0 of 4 done", run.count());
		assertTrue(run.stop().jobs.toString(), run.stop().jobs.get(0).contains("bird houses"));
		assertEquals("Digsite pendant: Fossil Island", run.stop().way.name);
	}

	@Test
	public void patchesSideBySideAreOneStop()
	{
		assertEquals("Catherby 3", order(Arrays.asList(patch("Catherby", "herb", "ready", 1, ""), patch("Catherby", "allotment", "ready", 1, ""), patch("Catherby", "flower", "ready", 1, ""))));
	}

	@Test
	public void aStopNearbyComesNextWhateverItsPlace()
	{
		String far = patch("Lumbridge", "tree", "ready", 2, "Lumbridge Teleport");
		String herb = patch("Catherby", "herb", "ready", 1, "Camelot Teleport"), fruit = patch("Catherby", "fruit_tree", "ready", 9, "Catherby Teleport");
		assertEquals("Lumbridge 1, Catherby 1, Catherby 1", order(Arrays.asList(far, fruit, herb)));
		SentRun run = plan.run("Mix", Arrays.asList(far, fruit, herb), farm, NOW);
		run.skip();
		assertEquals("Catherby Teleport", run.stop().way.name);
		run.skip();
		assertNull(run.stop().way);
	}

	@Test
	public void saplingsAndBirdHousesLeaveTheBagFirst()
	{
		String herb = patch("Ardougne", "herb", "ready", 1, ""), two = patch("Gnome Stronghold", "tree", "ready", 7, ""), one = patch("Lumbridge", "tree", "ready", 2, "");
		assertEquals("Gnome Stronghold 2, Lumbridge 1, Ardougne 1", order(Arrays.asList(herb, one, two, patch("Gnome Stronghold", "fruit_tree", "ready", 7, ""))));
	}

	@Test
	public void hesporiIsAFightOfItsOwnAndComesFirst()
	{
		String herb = patch("Farming Guild", "herb", "ready", 1, "Skills necklace"), tree = patch("Lumbridge", "tree", "ready", 2, ""), hespori = patch("Farming Guild", "hespori", "ready", 3, "Skills necklace");
		assertEquals("Hespori 1, Farming Guild 1, Lumbridge 1", order(Arrays.asList(tree, herb, hespori)));
		assertEquals("[Hespori: fight it once it's grown, then plant its seed, Then bank your fighting gear before the rest]",
			plan.run("Mix", Arrays.asList(tree, herb, hespori), farm, NOW).stop().jobs.toString());
	}

	private static List<Routines.Patch> all()
	{
		return PatchPredictor.load(new Gson()).every();
	}

	/* RuneLite has only been near two herb patches: the rest go in the run where the website would put them. */
	@Test
	public void aRunHasEveryPatchOfAKindWhetherOrNotRuneLiteHasSeenIt()
	{
		patch("Ardougne", "herb", "ready", 3, "Ardougne cloak 2");
		patch("Farming Guild", "herb", "growing", 8, "");
		List<Routines.Patch> every = FarmRows.every(farm, all());
		List<String> herbs = every.stream().filter(p -> "herb".equals(p.kind)).map(Routines.Patch::id).distinct().collect(Collectors.toList());
		List<FarmPlan.Stop> stops = plan.stops(herbs, every);
		assertEquals("Falador, Catherby, Ardougne, Port Phasmatys, Hosidius, Ortus Farm, Farming Guild, Troll Stronghold, Weiss, Harmony Island",
			stops.stream().map(s -> s.name).collect(Collectors.joining(", ")));
		SentRun run = plan.run("Herbs", herbs, every, NOW);
		assertEquals("[Herbs: harvest if ready, then plant]", run.stops.get(0).jobs.toString());
		assertEquals("Hosidius", plan.called("Kourend||herb"));
		assertTrue(plan.route(Collections.emptyList(), every, NOW).isEmpty());
		run.trim(farm, NOW);
		assertEquals("0 of 9 done", run.count());
	}

	@Test
	public void saysWhatToDoWithEachKind()
	{
		SentRun run = plan.run("Mix", Arrays.asList(patch("Catherby", "herb", "ready", 1, ""), patch("Catherby", "flower", "dead", 1, ""), patch("Catherby", "allotment", "empty", 1, "")), farm, NOW);
		assertEquals("[allotment: plant, flower: cure, or clear and replant, herb: harvest and replant]", run.stop().jobs.toString());
	}

	/* Spirit trees and compost bins are in no run. */
	@Test
	public void knowsWhereEveryPatchIs()
	{
		JsonObject table = new Gson().fromJson(new InputStreamReader(FarmPlan.class.getResourceAsStream("timetracking.json"), StandardCharsets.UTF_8), JsonObject.class);
		JsonObject kinds = table.getAsJsonObject("implKind");
		for (JsonElement r : table.getAsJsonArray("regions"))
		{
			String region = r.getAsJsonArray().get(0).getAsString();
			for (JsonElement p : r.getAsJsonArray().get(2).getAsJsonArray())
			{
				String impl = p.getAsJsonArray().get(2).getAsString(), kind = kinds.has(impl) ? kinds.get(impl).getAsString() : "";
				if (!kind.isEmpty() && !PatchGroups.COMPOST.equals(kind))
				{
					String id = region + "|" + p.getAsJsonArray().get(0).getAsString() + "|" + kind;
					assertEquals(id, 1, plan.stops(Arrays.asList(id), farm).size());
				}
			}
		}
	}
}
