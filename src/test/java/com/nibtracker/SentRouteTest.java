package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.runelite.api.Client;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import org.junit.Test;

/** A place sent from the website: handed to the map plugins, and marked by this one. */
public class SentRouteTest
{
	private static final WorldPoint VORKATH = new WorldPoint(2272, 4054, 0);

	private final List<PluginMessage> posted = new ArrayList<>();
	private final List<WorldMapPoint> pins = new ArrayList<>();
	private final Map<Integer, Map<Integer, Long>> items = new HashMap<>();
	private WorldPoint arrow;
	private String box;
	private boolean steps = true;
	private List<String> carried = Collections.emptyList();
	private WorldPoint me = new WorldPoint(3200, 3200, 0);
	private final Map<String, WorldPoint> near = new HashMap<>();
	private List<RouteClick> outlined = Collections.emptyList();
	private final List<Routines.Patch> every = PatchPredictor.load(new com.google.gson.Gson()).every();
	private boolean cave;
	private final Map<Integer, Long> pouch = new HashMap<>();
	private final Set<String> on = new HashSet<>(Collections.singletonList("Shortest Path"));
	private final Map<String, String> settings = new HashMap<>();

	private final Client client = (Client) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{Client.class}, (p, m, args) -> {
		switch (m.getName())
		{
			case "hasHintArrow":
				return arrow != null;
			case "getHintArrowPoint":
				return arrow;
			case "setHintArrow":
				arrow = (WorldPoint) args[0];
				return null;
			case "clearHintArrow":
				arrow = null;
				return null;
			default:
				throw new AssertionError(m.getName());
		}
	});

	private final SentRoute route = new SentRoute(client, new EventBus()
	{
		@Override
		public void post(Object e)
		{
			posted.add((PluginMessage) e);
		}
	}, new WorldMapPointManager()
	{
		@Override
		public void add(WorldMapPoint p)
		{
			pins.add(p);
		}

		@Override
		public void remove(WorldMapPoint p)
		{
			pins.remove(p);
		}
	}, null, null, null, null, null, null, null, new NibTrackerConfig()
	{
		@Override
		public boolean routeSteps()
		{
			return steps;
		}
	}, new ItemVersions(null)
	{
		@Override
		String name(int item)
		{
			return "Item " + item;
		}
	})
	{
		@Override
		void hide()
		{
			box = null;
		}

		@Override
		void box(RouteProgress at, String left, List<RouteSteps.Line> lines, String after)
		{
			box = at.run == null ? at.place + " " + left + " " + lines
				: at.run + " | " + at.place + " " + at.done + " of " + at.total + " done | " + lines.stream().map(l -> l.text + (l.done ? " (done)" : l.now ? " (now)" : "")).collect(Collectors.joining(" | ")) + " | " + after;
		}

		@Override
		void there(String text, String next)
		{
			box = text + " " + next;
		}

		@Override
		void outline(List<RouteClick> clicks)
		{
			outlined = clicks;
		}

		@Override
		WorldPoint seen(java.util.Collection<String> npcs)
		{
			return npcs.stream().map(near::get).filter(java.util.Objects::nonNull).findFirst().orElse(null);
		}

		@Override
		java.util.Collection<String> carried()
		{
			return carried;
		}

		@Override
		Map<Integer, Long> pouch()
		{
			return pouch;
		}

		@Override
		int farmingLevel()
		{
			return 45;
		}

		@Override
		String itemName(int id)
		{
			return id == 10 ? "Ranarr seed" : "Item " + id;
		}

		@Override
		boolean on(String plugin)
		{
			return on.contains(plugin);
		}

		@Override
		String setting(String key)
		{
			return settings.get(key);
		}

		@Override
		WorldPoint here()
		{
			return me;
		}

		@Override
		boolean inCave()
		{
			return cave;
		}
	};

	private static SentRun.Stop stop(String name, WorldPoint at)
	{
		return stop(name, at, null);
	}

	private static SentRun.Stop stop(String name, WorldPoint at, String part)
	{
		RouteSteps.Way way = new RouteSteps.Way(name + " tablet", new WorldPoint(at.getX() + 60, at.getY(), 0), Collections.singletonList("Run to the patch"));
		return new SentRun.Stop(name, at, way, Collections.singletonList("Herb: pick, then plant ranarr"), Collections.singletonList(new String[]{name, "herb"}), part);
	}

	@Test
	public void showsAFarmRunAStopAtATime()
	{
		WorldPoint catherby = new WorldPoint(2813, 3463, 0), ardougne = new WorldPoint(2670, 3374, 0);
		on.clear();
		List<Routines.Patch> farm = new ArrayList<>();
		route.patches(() -> farm, () -> every, () -> items);
		assertFalse(route.show(new SentRun("a", "Herb run", Arrays.asList(stop("Catherby", catherby), stop("Ardougne", ardougne)))));
		assertEquals("Herb run | Catherby 0 of 2 done | Teleport: Catherby tablet (now) | Run to the patch | Herb: pick, then plant ranarr | Next: Ardougne", box);
		assertEquals("RouteProgress(run=Herb run, place=Catherby, step=Teleport: Catherby tablet, done=0, total=2)", route.progress().toString());
		assertEquals(catherby, arrow);
		me = catherby;
		assertFalse(route.tick());
		assertEquals("Herb run | Catherby 0 of 2 done | Herb: pick, then plant ranarr (now) | Next: Ardougne", box);
		assertNull(arrow);
		assertEquals(0, pins.size());
		Routines.Patch p = new Routines.Patch("Catherby", "", "", "", 0, Long.MAX_VALUE, false);
		p.kind = "herb";
		farm.add(p);
		for (int i = 0; i < 4; i++)
		{
			route.tick();
		}
		assertTrue(box, box.startsWith("Herb run | Ardougne 1 of 2 done | Teleport: Ardougne tablet (now)") && box.endsWith("Last stop"));
		assertEquals(ardougne, arrow);
		assertEquals("Ardougne", pins.get(0).getTooltip());
		assertTrue(route.nextStop());
		assertEquals("Herb run done. null", box);
		assertEquals("Herb run done.", route.arrived());
		assertNull(arrow);
		assertEquals(0, pins.size());
		assertFalse(route.nextStop());
	}

	@Test
	public void aRunGoesByTheSeedVaultForWhatIsThere()
	{
		on.clear();
		route.patches(Collections::emptyList, () -> every, () -> items);
		items.put(InventoryID.BANK, Collections.singletonMap(20, 1L));
		items.put(InventoryID.SEED_VAULT, Collections.singletonMap(10, 5L));
		route.show(new SentRun("a", "Herb run", Collections.singletonList(stop("Catherby", new WorldPoint(2813, 3463, 0)))));
		route.bring(Collections.emptyList(), Map.of(4, 10, 5, 20));
		assertEquals("Herb run | Seed vault 0 of 1 done | Bank first: take item 20 (now) | Follow the yellow arrow, or the pin on your world map. | In the Farming Guild, take ranarr seed | Next: Catherby", box);
		assertEquals(new WorldPoint(1247, 3740, 0), arrow);
		items.put(InventoryID.INV, Map.of(10, 5L, 20, 1L));
		route.tick();
		assertEquals("Herb run | Catherby 0 of 1 done | Teleport: Catherby tablet (now) | Run to the patch | Herb: pick, then plant ranarr | Last stop", box);
		assertEquals("[With you, With you]", route.bag().stream().map(r -> r.where.label).collect(Collectors.toList()).toString());
		assertTrue(route.stops().get(0).now);
		route.clear();
		assertTrue(route.stops().isEmpty() && route.bag().isEmpty());
	}

	@Test
	public void eachPartThatGoesByTheBankHasABagOfItsOwn()
	{
		WorldPoint guild = new WorldPoint(1232, 3723, 0), catherby = new WorldPoint(2813, 3463, 0);
		route.patches(Collections::emptyList, () -> every, () -> items);
		items.put(InventoryID.BANK, Map.of(20, 1L, 30, 50L));
		route.show(new SentRun("a", "Mix", Arrays.asList(stop("Farming Guild", guild, "Hespori"), stop("Catherby", catherby, "Herb run"))));
		route.bring(Arrays.asList(new RunBag.Pack(Collections.singletonList("Hespori"), Collections.singletonList(new RunBag.Thing(20, 1, RunBag.Kind.BAG)), Collections.emptyList()),
			new RunBag.Pack(Arrays.asList("Herb run", "Tree run"), Collections.singletonList(new RunBag.Thing(30, 9, RunBag.Kind.RUNE)), Collections.emptyList())), Collections.emptyMap());
		assertTrue(box, box.contains("Bank first: take item 20 (now)"));
		items.put(InventoryID.INV, Map.of(20, 1L));
		route.tick();
		assertFalse(box, box.contains("Bank first"));
		me = guild;
		route.tick();
		route.nextStop();
		assertTrue(box, box.contains("Catherby") && box.contains("Bank first: take runes for your pouch (now)"));
		pouch.put(30, 9L);
		route.tick();
		assertFalse(box, box.contains("Bank first"));
		me = catherby;
		route.tick();
		pouch.clear();
		route.tick(); // cast on the way
		assertEquals(RunBag.Where.WITH_YOU, route.bag().get(0).where);
	}

	private String outlines()
	{
		return outlined.stream().map(c -> c.var != 0 ? String.valueOf(c.var) : c.name + " " + c.option + (c.pick == null ? "" : " " + c.pick)).collect(Collectors.joining(", "));
	}

	@Test
	public void aRunOutlinesTheVaultThenThePatchesLeftToDo()
	{
		List<Routines.Patch> farm = new ArrayList<>();
		route.patches(() -> farm, () -> every, () -> items);
		items.put(InventoryID.BANK, Collections.emptyMap());
		items.put(InventoryID.SEED_VAULT, Collections.singletonMap(10, 5L));
		WorldPoint falador = new WorldPoint(3055, 3308, 0);
		route.show(new SentRun("a", "Herb run", Collections.singletonList(new SentRun.Stop("Falador", falador, null, Arrays.asList("2 allotments: plant", "Herb: plant"),
			Arrays.asList(new String[]{"Falador", "allotment"}, new String[]{"Falador", "herb"}), null))));
		route.bring(Collections.emptyList(), Map.of(4, 10));
		route.tick();
		assertEquals("seed vault open", outlines());
		items.put(InventoryID.INV, Map.of(10, 5L));
		me = falador;
		route.tick();
		assertEquals(2, outlined.size());
		Routines.Patch one = every.stream().filter(p -> p.region.equals("Falador") && p.kind.equals("allotment")).findFirst().get();
		Routines.Patch grows = new Routines.Patch(one.region, one.name, "", "", 0, Long.MAX_VALUE, false);
		grows.kind = "allotment";
		farm.add(grows);
		route.tick();
		assertEquals(every.stream().filter(p -> p.region.equals("Falador") && p.kind.equals("herb")).map(p -> String.valueOf(p.var)).collect(Collectors.joining()), outlines());
	}

	@Test
	public void hesporiIsThroughItsCave()
	{
		route.patches(Collections::emptyList, () -> every, () -> items);
		me = new WorldPoint(1235, 3727, 0);
		route.show(new SentRun("a", "Hespori", Collections.singletonList(new SentRun.Stop("Farming Guild", new WorldPoint(1232, 3723, 0), null, Collections.singletonList("Hespori: fight it"),
			Collections.singletonList(new String[]{"Farming Guild", "hespori"}), null))));
		route.tick();
		assertEquals("cave enter", outlines());
		cave = true;
		route.tick();
		assertEquals("7908", outlines());
		assertNull(outlined.get(0).at);
	}

	@Test
	public void aRunThatEndsEarlyTakesItsPathOffTheMap()
	{
		route.show(new SentRun("a", "Herb run", Collections.singletonList(stop("Catherby", new WorldPoint(2813, 3463, 0)))));
		assertTrue(route.nextStop()); // the player never got there, so the planner wouldn't clear it
		assertEquals(Arrays.asList("path", "clear"), names());
	}

	@Test
	public void namesThePartOfTheRunItIsOn()
	{
		route.show(new SentRun("a", "Herbs, then trees", Arrays.asList(stop("Catherby", new WorldPoint(2813, 3463, 0), "Herb run"),
			stop("Lumbridge", new WorldPoint(3193, 3231, 0), "Tree run"), stop("Taverley", new WorldPoint(2936, 3438, 0), "Tree run"))));
		assertTrue(box, box.startsWith("Herb run | Catherby 0 of 1 done") && box.endsWith("Next: Tree run, Lumbridge"));
		route.nextStop();
		assertTrue(box, box.startsWith("Tree run | Lumbridge 0 of 2 done") && box.endsWith("Next: Taverley"));
	}

	@Test
	public void aPlaceTakesTheRunsPlace()
	{
		route.show(new SentRun("a", "Herb run", Collections.singletonList(stop("Catherby", new WorldPoint(2813, 3463, 0)))));
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		assertEquals(1, pins.size());
		assertFalse(route.nextStop());
		assertTrue(box, box.startsWith("Vorkath "));
	}

	@Test
	public void asksTheMapPluginsToPlanTheRoute()
	{
		assertTrue(route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE));
		assertEquals(1, posted.size());
		assertEquals("shortestpath", posted.get(0).getNamespace());
		assertEquals("path", posted.get(0).getName());
		assertEquals(Collections.singletonMap("target", VORKATH), posted.get(0).getData());
		assertEquals(1, pins.size());
		assertEquals("Vorkath", pins.get(0).getTooltip());
		assertNull(arrow); // the planner's own path is enough
	}

	private List<String> names()
	{
		return posted.stream().map(PluginMessage::getName).collect(Collectors.toList());
	}

	@Test
	public void withBothMapPluginsOnOnlyReimaginedWorldMapDraws()
	{
		on.add("Reimagined World Map");
		assertTrue(route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE));
		Map<?, ?> config = (Map<?, ?>) posted.get(0).getData().get("config");
		assertEquals(false, config.get("drawTiles"));
		assertEquals(false, config.get("drawMap"));
		assertEquals(false, config.get("showTransportInfo"));
		assertEquals(VORKATH, posted.get(0).getData().get("target"));
		me = VORKATH;
		assertTrue(route.tick()); // or Shortest Path would go on drawing nothing
		assertEquals(Arrays.asList("path", "clear"), names());
	}

	@Test
	public void shortestPathDrawsAgainOnceReimaginedWorldMapIsOff()
	{
		on.add("Reimagined World Map");
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		on.remove("Reimagined World Map");
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		assertEquals(Arrays.asList("path", "clear", "path"), names());
		assertFalse(posted.get(2).getData().containsKey("config"));
	}

	@Test
	public void shortestPathDrawsWhenItPlansForReimaginedWorldMap()
	{
		on.add("Reimagined World Map");
		settings.put("routePlanner", "SHORTEST_PATH");
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		assertFalse(posted.get(0).getData().containsKey("config"));
		settings.clear();
		settings.put("routeFollowPlugins", "false"); // it wouldn't draw ours at all
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		assertFalse(posted.get(1).getData().containsKey("config"));
	}

	@Test
	public void pointsTheWayItselfWithoutAPlanner()
	{
		on.clear();
		assertFalse(route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE));
		assertEquals(VORKATH, arrow);
		assertEquals(1, pins.size());
		arrow = null; // the game drops it on a world hop
		route.tick();
		assertEquals(VORKATH, arrow);
	}

	@Test
	public void leavesTheGamesOwnArrowAlone()
	{
		on.clear();
		arrow = new WorldPoint(1, 1, 0);
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		assertEquals(new WorldPoint(1, 1, 0), arrow);
		route.clear();
		assertEquals(new WorldPoint(1, 1, 0), arrow);
	}

	@Test
	public void aNewPlaceReplacesTheLast()
	{
		on.clear();
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		WorldPoint zulrah = new WorldPoint(2200, 3056, 0);
		route.show("Zulrah", zulrah, Collections.emptyList(), RouteClick.End.NONE);
		assertEquals(1, pins.size());
		assertEquals("Zulrah", pins.get(0).getTooltip());
		assertEquals(zulrah, arrow);
	}

	@Test
	public void takesItsMarksDownOnArrival()
	{
		on.clear();
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		me = null; // not in the world yet
		assertFalse(route.tick());
		me = new WorldPoint(2272, 4054, 1); // right tile, wrong floor
		assertFalse(route.tick());
		me = new WorldPoint(2275, 4050, 0);
		assertTrue(route.tick());
		assertEquals(0, pins.size());
		assertNull(arrow);
		assertEquals(1, posted.size()); // the planner clears its own path when you arrive
		assertFalse(route.tick());
		route.clear();
		assertEquals(1, posted.size()); // nothing of ours left to clear
	}

	@Test
	public void clearingAlsoClearsThePlannersPath()
	{
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		route.clear();
		assertEquals(0, pins.size());
		assertEquals("clear", posted.get(1).getName());
		assertTrue(posted.get(1).getData().isEmpty());
	}

	@Test
	public void theBoxSaysWhereToHowFarAndTheSteps()
	{
		RouteSteps.Way boots = new RouteSteps.Way("Fremennik sea boots", new WorldPoint(2643, 3675, 0), Arrays.asList("Run about 22 steps", "Torfinn's boat"));
		RouteSteps.Way lyre = new RouteSteps.Way("Enchanted lyre: Rellekka", new WorldPoint(2662, 3644, 0), Collections.singletonList("Run about 72 steps"));
		WorldPoint boat = new WorldPoint(2640, 3697, 0);
		route.show("Vorkath", boat, Arrays.asList(boots, lyre), RouteClick.End.NONE);
		assertEquals("Vorkath Far away [> Teleport with one of these:, - Fremennik sea boots, - Enchanted lyre: Rellekka]", box);
		carried = Arrays.asList("Shark", "Enchanted lyre(5)");
		route.tick();
		assertEquals("Vorkath Far away [> 1. Teleport: Enchanted lyre: Rellekka, 2. Run about 72 steps]", box);
		carried = Arrays.asList("Fremennik sea boots 4", "Enchanted lyre(5)");
		route.tick();
		assertEquals("Vorkath Far away [> 1. Teleport: Fremennik sea boots, 2. Run about 22 steps, 3. Torfinn's boat]", box);
		me = new WorldPoint(2643, 3675, 0);
		route.tick();
		assertEquals("Vorkath 22 tiles [[x] 1. Teleport: Fremennik sea boots, > 2. Run about 22 steps, 3. Torfinn's boat]", box);
		steps = false;
		route.tick();
		assertNull(box);
		steps = true;
		me = boat;
		route.tick();
		assertEquals("You're there: Vorkath Torfinn's boat", box);
	}

	@Test
	public void theBoxFollowsWhicheverTeleportWasUsed()
	{
		RouteSteps.Way boots = new RouteSteps.Way("Fremennik sea boots", new WorldPoint(2643, 3675, 0), Collections.singletonList("Run"));
		RouteSteps.Way lyre = new RouteSteps.Way("Enchanted lyre: Rellekka", new WorldPoint(2690, 3600, 0), Collections.singletonList("Walk"));
		carried = Collections.singletonList("Fremennik sea boots 4");
		route.show("Vorkath", VORKATH, Arrays.asList(boots, lyre), RouteClick.End.NONE);
		me = new WorldPoint(2690, 3600, 0);
		route.tick();
		assertTrue(box, box.endsWith("[[x] 1. Teleport: Enchanted lyre: Rellekka, > 2. Walk]"));
	}

	@Test
	public void theBoxShowsForAPlaceWithoutSteps()
	{
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		assertEquals("Vorkath Far away [> Follow the route your map plugin draws.]", box);
		on.clear();
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		assertTrue(box, box.contains("arrow"));
		route.clear();
		assertNull(box);
	}

	private static final WorldPoint ASLEEP = new WorldPoint(2272, 4065, 0);
	private static final WorldPoint BOAT = new WorldPoint(2640, 3697, 0);
	private static final WorldPoint UNGAEL = new WorldPoint(2277, 4034, 0);
	private static final RouteClick TORFINN = new RouteClick("Torfinn", "Ungael", new WorldPoint(2641, 3697, 0), "Right-click Torfinn, then Ungael");
	private static final RouteClick ICE = new RouteClick("Ice chunks", "Climb-over", new WorldPoint(2272, 4053, 0), "Climb over the ice chunks");
	private static final RouteClick MANHOLE = new RouteClick("Manhole", "Climb-down", new WorldPoint(3236, 3458, 0), null);

	private void toVorkath()
	{
		RouteSteps.Way boots = new RouteSteps.Way("Fremennik sea boots", new WorldPoint(2643, 3675, 0), Collections.singletonList("Run about 22 steps"));
		carried = Collections.singletonList("Fremennik sea boots 4");
		route.show("Vorkath", BOAT, Collections.singletonList(boots), new RouteClick.End(Arrays.asList(TORFINN, ICE), Collections.singletonList("Vorkath")));
	}

	@Test
	public void staysUpPastTheBoatUntilTheBossIsInView()
	{
		toVorkath();
		assertEquals("Vorkath Far away [> 1. Teleport: Fremennik sea boots, 2. Run about 22 steps, 3. Right-click Torfinn, then Ungael, 4. Climb over the ice chunks]", box);
		assertEquals(Arrays.asList(TORFINN, ICE), outlined);
		me = BOAT;
		assertFalse(route.tick());
		assertEquals("Vorkath Nearly there [[x] 1. Teleport: Fremennik sea boots, [x] 2. Run about 22 steps, > 3. Right-click Torfinn, then Ungael, 4. Climb over the ice chunks]", box);
		me = UNGAEL;
		assertFalse(route.tick());
		assertEquals("Vorkath Nearly there [[x] 1. Teleport: Fremennik sea boots, [x] 2. Run about 22 steps, [x] 3. Right-click Torfinn, then Ungael, > 4. Climb over the ice chunks]", box);
		assertEquals(0, pins.size()); // the place on the map is behind you
		near.put("Vorkath", ASLEEP);
		me = new WorldPoint(2272, 4051, 0); // in view over the ice, which is still in the way
		assertFalse(route.tick());
		assertEquals(Arrays.asList(TORFINN, ICE), outlined);
		me = new WorldPoint(2272, 4055, 0);
		assertTrue(route.tick());
		assertEquals("You're at Vorkath null", box);
		assertEquals(Collections.emptyList(), outlined); // nothing is pointed out in a fight
		assertFalse(route.tick());
	}

	@Test
	public void aBossSeenBeforeTheEntranceIsNotReached()
	{
		toVorkath();
		near.put("Vorkath", ASLEEP);
		me = new WorldPoint(2643, 3675, 0);
		assertFalse(route.tick());
		me = BOAT;
		assertFalse(route.tick());
	}

	@Test
	public void aTeleportPastTheEntranceStillArrives()
	{
		toVorkath();
		me = new WorldPoint(2272, 4060, 0);
		assertFalse(route.tick());
		near.put("Vorkath", ASLEEP);
		assertTrue(route.tick());
	}

	@Test
	public void aTeleportThatLandsInsideHasNoEntranceStep()
	{
		RouteSteps.Way inside = new RouteSteps.Way("Games necklace: Corporeal Beast", new WorldPoint(2964, 4382, 2), Collections.singletonList("Lands inside, already past the cave"));
		inside.inside = true;
		RouteClick cave = new RouteClick("Cave", "Enter", new WorldPoint(3206, 3681, 0), "Enter the cave");
		carried = Collections.singletonList("Games necklace(8)");
		route.show("Corporeal Beast", new WorldPoint(3206, 3681, 0), Collections.singletonList(inside), new RouteClick.End(Collections.singletonList(cave), Collections.singletonList("Corporeal Beast")));
		assertEquals("Corporeal Beast 481 tiles [> 1. Teleport: Games necklace: Corporeal Beast, 2. Lands inside, already past the cave]", box);
	}

	private static final RouteClick ROCKS_LOW = new RouteClick("Rocks", "Climb", new WorldPoint(2700, 3600, 0), null);
	private static final RouteClick ROCKS_HIGH = new RouteClick("Rocks", "Climb", new WorldPoint(2700, 3604, 0), null);
	private static final RouteClick TRAPDOOR = new RouteClick("Trapdoor", "Climb-down", new WorldPoint(2700, 3630, 0), null);
	private static final WorldPoint LAIR = new WorldPoint(2720, 10030, 0);

	private void toTheLair(String... said)
	{
		RouteSteps.Way glory = new RouteSteps.Way("Amulet of glory: Edgeville", new WorldPoint(2700, 3580, 0), Arrays.asList(said));
		glory.clicks = Arrays.asList(ROCKS_LOW, ROCKS_HIGH, TRAPDOOR);
		carried = Collections.singletonList("Amulet of glory(4)");
		route.show("The lair", LAIR, Collections.singletonList(glory), RouteClick.End.NONE);
	}

	/** Goes there a run at a time, and says which line stands out. */
	private String now(int x, int y)
	{
		if (Math.abs(me.getX() - x) < 50 && Math.abs(me.getY() - y) < 100)
		{
			while (me.getX() != x || me.getY() != y)
			{
				me = me.dx(Math.max(-2, Math.min(2, x - me.getX()))).dy(Math.max(-2, Math.min(2, y - me.getY())));
				route.tick();
			}
		}
		else
		{
			me = new WorldPoint(x, y, 0);
			route.tick();
		}
		String from = box.substring(box.indexOf("> ") + 2);
		return from.substring(0, from.indexOf('.'));
	}

	@Test
	public void eachStepStandsOutInTurn()
	{
		toTheLair("Climb the rocks, 2 times", "Climb down the trapdoor", "Run about 60 steps");
		assertTrue(box, box.contains("[> 1. Teleport"));
		assertEquals("2", now(2700, 3581));
		assertEquals("2", now(2700, 3599));
		assertEquals("2", now(2700, 3602)); // between the two
		assertEquals("3", now(2700, 3612));
		assertEquals("3", now(2700, 3629));
		assertEquals("4", now(2700, 10030));
		assertTrue(box, box.contains("[x] 1. Teleport") && box.contains("[x] 2. Climb the rocks, 2 times, [x] 3. Climb down the trapdoor, > 4. Run"));
	}

	@Test
	public void stepsWrittenOutOneByOneAreFollowedOneByOne()
	{
		toTheLair("Climb the rocks", "Climb the rocks", "Climb down the trapdoor", "Run about 60 steps");
		now(2700, 3581);
		assertEquals("2", now(2700, 3599));
		assertEquals("3", now(2700, 3602));
		assertEquals("4", now(2700, 3612));
		assertEquals("4", now(2700, 3629));
		assertEquals("5", now(2700, 10030));
	}

	@Test
	public void teleportingAwayStartsTheStepsAgain()
	{
		toTheLair("Climb the rocks, 2 times", "Climb down the trapdoor", "Run about 60 steps");
		now(2700, 3581);
		assertEquals("3", now(2700, 3615));
		assertEquals("1", now(3200, 3200));
		assertEquals("2", now(2700, 3580));
	}

	@Test
	public void aPlayerAlreadyNearerThanTheTeleportSkipsIt()
	{
		toVorkath();
		me = new WorldPoint(2640, 3683, 0);
		route.tick();
		assertTrue(box, box.contains("[x] 1. Teleport: Fremennik sea boots, > 2. Run about 22 steps"));
		me = new WorldPoint(2540, 3697, 0); // the boots would be quicker
		toVorkath();
		assertTrue(box, box.contains("> 1. Teleport"));
	}

	@Test
	public void turningBackAtTheEntranceIsNotGoingIn()
	{
		toVorkath();
		me = BOAT;
		route.tick();
		for (int y = 3695; y > 3680; y -= 2)
		{
			me = new WorldPoint(2640, y, 0);
			assertFalse(route.tick());
		}
		assertTrue(box, box.contains("> 3. Right-click Torfinn"));
		assertEquals(1, pins.size());
	}

	@Test
	public void withoutABossToWaitForGoingInIsEnough()
	{
		RouteClick cave = new RouteClick("Cave entrance", "Enter", new WorldPoint(2437, 5166, 0), "Go in at the cave entrance");
		WorldPoint outside = new WorldPoint(2438, 5168, 0);
		route.show("TzTok-Jad", outside, Collections.emptyList(), new RouteClick.End(Collections.singletonList(cave), Collections.emptyList()));
		me = outside;
		assertFalse(route.tick());
		me = new WorldPoint(2438, 5170, 0); // a step away
		assertFalse(route.tick());
		me = new WorldPoint(2413, 5117, 0);
		assertTrue(route.tick());
		assertEquals("You're at TzTok-Jad null", box);
	}

	@Test
	public void aBossInTheOpenIsReachedWhenItIsInView()
	{
		WorldPoint field = new WorldPoint(2976, 3858, 0);
		route.show("Chaos Fanatic", field, Collections.emptyList(), new RouteClick.End(Collections.emptyList(), Collections.singletonList("Chaos Fanatic")));
		me = field;
		assertFalse(route.tick()); // not back yet from its last death
		assertEquals("Chaos Fanatic Nearly there [> Follow the route your map plugin draws.]", box);
		near.put("Chaos Fanatic", field);
		assertTrue(route.tick());
	}

	@Test
	public void outlinesWhatToClickOnTheWayToo()
	{
		RouteSteps.Way way = new RouteSteps.Way("Varrock teleport", new WorldPoint(3213, 3424, 0), Collections.singletonList("Climb down the manhole"));
		way.clicks = Collections.singletonList(MANHOLE);
		RouteSteps.Way other = new RouteSteps.Way("Ring of the elements", new WorldPoint(3288, 3468, 0), Collections.singletonList("Climb down the manhole"));
		other.clicks = Collections.singletonList(MANHOLE);
		route.show("Moss giants", new WorldPoint(3160, 9900, 0), Arrays.asList(way, other), RouteClick.End.NONE);
		assertEquals(Collections.singletonList(MANHOLE), outlined);
		me = new WorldPoint(3160, 9900, 0);
		assertTrue(route.tick());
		assertEquals("You're there: Moss giants Climb down the manhole", box);
		assertEquals(Collections.emptyList(), outlined);
	}

	@Test
	public void theArrivalStaysOnScreenForAWhile()
	{
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		me = VORKATH;
		assertTrue(route.tick());
		for (int i = 0; i < 15; i++)
		{
			assertFalse(route.tick());
			assertEquals("You're there: Vorkath null", box);
		}
		route.tick();
		assertNull(box);
	}

	@Test
	public void clearingTakesTheArrivalAndTheOutlineOff()
	{
		toVorkath();
		route.clear();
		assertNull(box);
		assertEquals(Collections.emptyList(), outlined);
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		me = VORKATH;
		route.tick();
		route.clear();
		assertNull(box);
	}

	@Test
	public void saysWhatToDoOnArrival()
	{
		RouteSteps.Way boots = new RouteSteps.Way("Fremennik sea boots", new WorldPoint(2643, 3675, 0), Arrays.asList("Run about 22 steps", "Torfinn's boat: He sails you to Ungael"));
		route.show("Vorkath", VORKATH, Collections.singletonList(boots), RouteClick.End.NONE);
		me = VORKATH;
		assertTrue(route.tick());
		assertEquals("You're there: Vorkath. Torfinn's boat: He sails you to Ungael", route.arrived());
		route.show("Vorkath", VORKATH, Collections.emptyList(), RouteClick.End.NONE);
		assertTrue(route.tick());
		assertEquals("You're there: Vorkath.", route.arrived());
	}

	@Test
	public void knowsATeleportByItsItem()
	{
		List<String> have = Arrays.asList("Games necklace(8)", "Rada's blessing 3", "Varrock teleport", "Teleport crystal (4)");
		for (String way : new String[]{"Games necklace: Corporeal Beast", "Rada's blessing: Mount Karuulm", "Rada's blessing (88 Agility)", "Varrock teleport", "Teleport crystal: Prifddinas"})
		{
			assertTrue(way, RouteSteps.carries(way, have));
		}
		for (String way : new String[]{"Fairy ring BLP", "Ring of dueling: Ferox Enclave", "Falador teleport", "Amulet of glory: Edgeville (60 Agility)"})
		{
			assertFalse(way, RouteSteps.carries(way, have));
		}
		assertTrue(RouteSteps.carries("Fairy ring BIQ (86 Agility)", Collections.singletonList("Dramen staff")));
	}
}
