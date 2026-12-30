package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

/** Finding what to outline among the people and objects round the way in. */
public class RouteClickOverlayTest
{
	private static final int BASE_X = 2600, BASE_Y = 3650;
	private static final WorldPoint DOCK = new WorldPoint(2641, 3697, 0);

	private final List<NPC> npcs = new ArrayList<>();
	private final Tile[][][] tiles = new Tile[4][104][104];
	private final Map<Integer, ObjectComposition> things = new HashMap<>();
	private WorldPoint me = DOCK;

	private final WorldView view = of(WorldView.class, "isInstance", false, "getBaseX", BASE_X, "getBaseY", BASE_Y, "getSizeX", 104, "getSizeY", 104,
		"getPlane", 0, "getId", -1, "contains", true, "getScene", of(Scene.class, "getTiles", tiles), "npcs", new IndexedObjectSet<NPC>()
		{
			@Override
			public NPC byIndex(int i)
			{
				return i < npcs.size() ? npcs.get(i) : null;
			}

			@Override
			public Iterator<NPC> iterator()
			{
				return npcs.iterator();
			}
		});

	private final Client client = make(Client.class, (p, m, args) -> {
		switch (m.getName())
		{
			case "getLocalPlayer":
				return of(Player.class, "getWorldLocation", me);
			case "getTopLevelWorldView":
			case "getWorldView":
				return view;
			case "getObjectDefinition":
				return things.get((Integer) args[0]);
			default:
				throw new AssertionError(m.getName());
		}
	});

	private final RouteClickOverlay overlay = new RouteClickOverlay(client, null);

	private static <T> T make(Class<T> type, InvocationHandler h)
	{
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class[]{type}, h));
	}

	/** Something from the game that answers only these. */
	private static <T> T of(Class<T> type, Object... answers)
	{
		return make(type, (p, m, args) -> {
			for (int i = 0; i < answers.length; i += 2)
			{
				if (answers[i].equals(m.getName()))
				{
					return answers[i + 1];
				}
			}
			throw new AssertionError(type.getSimpleName() + "." + m.getName());
		});
	}

	private void npc(String name, int x, int y, String... actions)
	{
		npcs.add(of(NPC.class, "getIndex", npcs.size(), "getName", name, "getWorldLocation", new WorldPoint(x, y, 0), "getLocalLocation", LocalPoint.fromWorld(view, x, y), "getTransformedComposition",
			of(NPCComposition.class, "getName", name, "getActions", actions)));
	}

	private void object(int id, int x, int y, boolean wall)
	{
		tiles[0][x - BASE_X][y - BASE_Y] = of(Tile.class, "getGameObjects", wall ? new GameObject[1] : new GameObject[]{of(GameObject.class, "getId", id, "getWorldLocation", new WorldPoint(x, y, 0))},
			"getWallObject", wall ? of(WallObject.class, "getId", id, "getWorldLocation", new WorldPoint(x, y, 0)) : null, "getDecorativeObject", null, "getGroundObject", null);
	}

	private void is(int id, String name, String... actions)
	{
		things.put(id, of(ObjectComposition.class, "getName", name, "getActions", actions, "getImpostorIds", null));
	}

	private List<String> look(RouteClick... clicks)
	{
		overlay.look(Arrays.asList(clicks));
		return outlined();
	}

	private List<String> outlined()
	{
		return overlay.found.stream().filter(overlay::still).map(f -> (f.npc != null ? "npc " : "object " + f.object.getId() + " ") + f.option).collect(Collectors.toList());
	}

	private static final RouteClick TORFINN = new RouteClick("Torfinn", "Ungael", DOCK, "Right-click Torfinn, then Ungael");

	@Test
	public void findsAPersonWhoWanders()
	{
		npc("Fremennik", 2641, 3697, "Talk-to");
		npc("Torfinn", 2638, 3695, "Talk-to", null, "Ungael");
		assertEquals(Collections.singletonList("npc Ungael"), look(TORFINN));
		me = new WorldPoint(2641, 3650, 0); // too far to see
		assertEquals(Collections.emptyList(), look(TORFINN));
	}

	@Test
	public void outlinesTorfinnBeforeTheFirstTripToo()
	{
		npc("Torfinn", 2641, 3697, "Talk-to");
		assertEquals(Collections.singletonList("npc null"), look(TORFINN));
	}

	@Test
	public void letsGoOfSomeoneWhoIsGoneBeforeTheNextLook()
	{
		npc("Torfinn", 2641, 3697, "Talk-to", "Ungael");
		look(TORFINN);
		npcs.clear(); // the boat has left
		assertEquals(Collections.emptyList(), outlined());
		assertNull(overlay.render(null));
	}

	@Test
	public void findsAnObjectNearTheTileAndSkipsTheRest()
	{
		is(1, "Rock");
		is(2, "Ladder", "Climb-down");
		is(3, "Gate", null, "Open");
		object(1, 2641, 3697, false);
		object(2, 2642, 3697, false);
		object(3, 2643, 3699, true);
		assertEquals(Collections.singletonList("object 3 Open"), look(new RouteClick("Gate", "Open", DOCK, null)));
		assertEquals(Collections.singletonList("object 2 Climb-down"), look(new RouteClick("Kings' ladder", "Climb-down", DOCK, null)));
		assertEquals(Collections.emptyList(), look(new RouteClick("Altar", "Pray-at", DOCK, null)));
	}

	@Test
	public void readsAnObjectAsItIsNow()
	{
		ObjectComposition now = of(ObjectComposition.class, "getName", "Roof Entrance", "getActions", new String[]{"Go-through"});
		things.put(4, of(ObjectComposition.class, "getName", "null", "getActions", new String[5], "getImpostorIds", new int[]{5}, "getImpostor", now));
		object(4, 2641, 3697, false);
		assertEquals(Collections.singletonList("object 4 Go-through"), look(new RouteClick("Roof entrance", "Go-through", DOCK, null)));
	}

	private void patch(int id, int varbit, int varp, String name, String... actions)
	{
		things.put(id, of(ObjectComposition.class, "getImpostorIds", new int[]{5}, "getVarbitId", varbit, "getVarPlayerId", varp,
			"getImpostor", of(ObjectComposition.class, "getName", name, "getActions", actions)));
	}

	@Test
	public void outlinesThePatchByWhereTheGameKeepsIt()
	{
		patch(6, 4771, -1, "Herb patch", "Rake", "Inspect");
		patch(7, 4771, -1, "Papaya tree", "Pick-papaya", "Inspect"); // another place's patch, kept in the same varbit
		patch(8, -1, 1626, "Yew birdhouse", "Interact", "Empty", "Reset");
		object(6, 2643, 3697, false);
		object(7, 2641, 3675, false);
		object(8, 2645, 3697, false);
		assertEquals(Collections.singletonList("object 6 Rake"), look(new RouteClick("", "", DOCK, null, null, 4771)));
		patch(6, 4771, -1, "Herb patch", "Inspect");
		assertEquals(Collections.singletonList("object 6 Plant"), look(new RouteClick("", "", null, null, null, 4771)));
		patch(6, 4771, -1, "Herbs", "Inspect", "Guide"); // growing
		assertEquals(Collections.emptyList(), look(new RouteClick("", "", DOCK, null, null, 4771)));
		assertEquals(Collections.singletonList("object 8 Reset"), look(new RouteClick("", "", DOCK, null, null, -1626)));
	}

	@Test
	public void outlinesNothingWithoutARoute()
	{
		npc("Torfinn", 2641, 3697, "Talk-to", "Ungael");
		look(TORFINN);
		assertEquals(Collections.emptyList(), look());
	}

	@Test
	public void knowsWhenTheBossIsInView()
	{
		npc("Vor\u00a0kath", 2641, 3697);
		assertEquals(DOCK, overlay.seen(Collections.singletonList("vor kath")));
		assertNull(overlay.seen(Collections.singletonList("Zulrah")));
	}
}
