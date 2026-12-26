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
		List<String> ids = new ArrayList<>(plan.birdHouses());
		assertEquals(4, ids.size());
		patch("Fossil Island", "birdhouse", "ready", 3, "Digsite pendant");
		ids.add(patch("Taverley", "tree", "ready", 9, "Falador Teleport"));
		ids.add(patch("Lumbridge", "tree", "growing", 1, "Lumbridge Teleport"));
		String order = order(ids);
		assertTrue(order, order.startsWith("Lumbridge 1, ") && order.endsWith(", Taverley 1"));
		assertEquals(4, plan.stops(ids, farm).size());
		SentRun run = plan.run("Trees and bird houses", ids, farm, NOW);
		assertEquals("0 of 4 done", run.count());
		assertEquals("", run.id);
		run.trim(farm, NOW);
		assertEquals("0 of 3 done", run.count());
		assertTrue(run.stop().jobs.toString(), run.stop().jobs.get(0).contains("bird houses"));
		assertEquals("Digsite pendant", run.stop().way.name);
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
		assertEquals("Catherby 1, Catherby 1, Lumbridge 1", order(Arrays.asList(far, fruit, herb)));
		SentRun run = plan.run("Mix", Arrays.asList(far, fruit, herb), farm, NOW);
		run.skip();
		assertNull(run.stop().way);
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
