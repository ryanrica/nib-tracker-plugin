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
	private WorldPoint arrow;
	private WorldPoint me = new WorldPoint(3200, 3200, 0);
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
	}, null, null)
	{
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
	};

	@Test
	public void asksTheMapPluginsToPlanTheRoute()
	{
		assertTrue(route.show("Vorkath", VORKATH));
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
		assertTrue(route.show("Vorkath", VORKATH));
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
		route.show("Vorkath", VORKATH);
		on.remove("Reimagined World Map");
		route.show("Vorkath", VORKATH);
		assertEquals(Arrays.asList("path", "clear", "path"), names());
		assertFalse(posted.get(2).getData().containsKey("config"));
	}

	@Test
	public void shortestPathDrawsWhenItPlansForReimaginedWorldMap()
	{
		on.add("Reimagined World Map");
		settings.put("routePlanner", "SHORTEST_PATH");
		route.show("Vorkath", VORKATH);
		assertFalse(posted.get(0).getData().containsKey("config"));
		settings.clear();
		settings.put("routeFollowPlugins", "false"); // it wouldn't draw ours at all
		route.show("Vorkath", VORKATH);
		assertFalse(posted.get(1).getData().containsKey("config"));
	}

	@Test
	public void pointsTheWayItselfWithoutAPlanner()
	{
		on.clear();
		assertFalse(route.show("Vorkath", VORKATH));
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
		route.show("Vorkath", VORKATH);
		assertEquals(new WorldPoint(1, 1, 0), arrow);
		route.clear();
		assertEquals(new WorldPoint(1, 1, 0), arrow);
	}

	@Test
	public void aNewPlaceReplacesTheLast()
	{
		on.clear();
		route.show("Vorkath", VORKATH);
		WorldPoint zulrah = new WorldPoint(2200, 3056, 0);
		route.show("Zulrah", zulrah);
		assertEquals(1, pins.size());
		assertEquals("Zulrah", pins.get(0).getTooltip());
		assertEquals(zulrah, arrow);
	}

	@Test
	public void takesItsMarksDownOnArrival()
	{
		on.clear();
		route.show("Vorkath", VORKATH);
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
		route.show("Vorkath", VORKATH);
		route.clear();
		assertEquals(0, pins.size());
		assertEquals("clear", posted.get(1).getName());
		assertTrue(posted.get(1).getData().isEmpty());
	}
}
