package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.Rectangle;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import org.junit.Test;

/** What to point out in the game's own menus, and on a patch. */
public class RouteScreenTest
{
	private static final Map<Integer, String> ITEMS = Map.of(1, "Digsite pendant (5)", 2, "Yew sapling", 3, "Ranarr seed", 4, "Dramen staff");
	private final Map<Integer, Widget> widgets = new HashMap<>();
	private final RouteClickOverlay clicks = new RouteClickOverlay(null, null);
	private final RouteScreenOverlay screen = new RouteScreenOverlay((Client) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{Client.class},
		(p, m, args) -> widgets.get((Integer) args[0])), null, clicks)
	{
		@Override
		String name(int item)
		{
			return ITEMS.get(item);
		}
	};

	/** A widget with an item or a line of text, at its own spot on the screen: x says which. */
	private static Widget widget(int x, int item, String text, boolean hidden, Widget... in)
	{
		Map<String, Object> is = new HashMap<>();
		is.put("getItemId", item);
		is.put("getText", text);
		is.put("isHidden", hidden);
		is.put("getName", "");
		is.put("getDynamicChildren", in);
		is.put("getBounds", new Rectangle(x, 0, 10, 10));
		return (Widget) Proxy.newProxyInstance(RouteScreenTest.class.getClassLoader(), new Class[]{Widget.class}, (p, m, args) -> is.get(m.getName()));
	}

	private String found()
	{
		StringBuilder out = new StringBuilder();
		screen.found.forEach(r -> out.append(r.x).append(' '));
		return out.toString().trim();
	}

	private static final RouteSteps.Way PENDANT = Mushtrees.pendant("Digsite pendant");

	@Test
	public void outlinesTheTeleportWhereverItIs()
	{
		Widget pendant = widget(1, 1, "", false), yew = widget(2, 2, "", false);
		widgets.put(InterfaceID.Inventory.ITEMS, widget(0, -1, "", false, pendant, yew));
		screen.look(PENDANT, Collections.emptyList(), i -> false);
		assertEquals("1", found());
		widgets.put(InterfaceID.Inventory.ITEMS, widget(0, -1, "", true, pendant, yew)); // another tab is open
		widgets.put(InterfaceID.ToplevelOsrsStretch.STONE3, widget(9, -1, "", false));
		screen.look(PENDANT, Collections.emptyList(), i -> false);
		assertEquals("9", found());
		widgets.clear();
		widgets.put(InterfaceID.Wornitems.SLOT2, widget(0, -1, "", false, pendant));
		widgets.put(InterfaceID.Chatmenu.OPTIONS, widget(0, -1, "", false, widget(3, -1, "Digsite", false), widget(4, -1, "Fossil Island", false)));
		screen.look(PENDANT, Collections.emptyList(), i -> false);
		assertEquals("1 4", found());
		screen.look(null, Collections.emptyList(), i -> false);
		assertEquals("", found());
	}

	@Test
	public void outlinesTheMushtreesPlaceAndWhatToPlant()
	{
		widgets.put(InterfaceID.FossilMushtrees.CONTENT, widget(0, -1, "", false, widget(1, -1, "1: House on the Hill", false), widget(2, -1, "4: Mushroom Meadow", false)));
		screen.look(null, Mushtrees.way(PENDANT.land, new net.runelite.api.coords.WorldPoint(3677, 3882, 0)).clicks, i -> false);
		assertEquals("2", found());
		widgets.clear();
		widgets.put(InterfaceID.Inventory.ITEMS, widget(0, -1, "", false, widget(1, 1, "", false), widget(2, 2, "", false)));
		clicks.found = Collections.singletonList(new RouteClickOverlay.Found("Tree patch", null, null, "Plant"));
		screen.look(null, Collections.emptyList(), "Yew sapling"::equals);
		assertEquals("2", found());
	}

	@Test
	public void leavesTheFairyRingStaffAlone()
	{
		RouteSteps.Way ring = new RouteSteps.Way("Fairy ring CIR", PENDANT.land, Collections.emptyList());
		Widget staff = widget(1, 4, "", false);
		widgets.put(InterfaceID.ToplevelOsrsStretch.STONE4, widget(9, -1, "", false));
		widgets.put(InterfaceID.Wornitems.SLOT3, widget(0, -1, "", true, staff)); // worn, with another tab open
		screen.look(ring, Collections.emptyList(), i -> false);
		assertEquals("", found());
		widgets.clear();
		widgets.put(InterfaceID.Inventory.ITEMS, widget(0, -1, "", false, staff));
		screen.look(ring, Collections.emptyList(), i -> false);
		assertEquals("", found());
		widgets.put(InterfaceID.FairyringsLog.CONTENTS, widget(0, -1, "", false, widget(5, -1, "C I R", false)));
		screen.look(ring, Collections.emptyList(), i -> false);
		assertEquals("5", found());
	}

	private static MenuEntry entry(String[] option, String target, int item)
	{
		return (MenuEntry) Proxy.newProxyInstance(RouteScreenTest.class.getClassLoader(), new Class[]{MenuEntry.class}, (p, m, args) -> {
			switch (m.getName())
			{
				case "getOption":
					return option[0];
				case "setOption":
					option[0] = (String) args[0];
					return p;
				case "getTarget":
					return target;
				case "getItemId":
					return item;
				case "hashCode":
					return System.identityHashCode(p);
				case "equals":
					return p == args[0];
				default:
					return null;
			}
		});
	}

	private List<String> menu(String... options)
	{
		String[][] all = Arrays.stream(options).map(o -> new String[]{o}).toArray(String[][]::new);
		MenuOpened e = new MenuOpened();
		e.setMenuEntries(Arrays.stream(all).map(o -> entry(o, o[0].equals("Reset") ? "<col=ffff>Yew birdhouse" : "<col=ff9040>Digsite pendant (5)</col>", 1)).toArray(MenuEntry[]::new));
		screen.onMenuOpened(e);
		return Arrays.stream(all).map(o -> o[0].startsWith("<col=") ? "*" + RouteClick.plain(o[0]) : o[0]).collect(java.util.stream.Collectors.toList());
	}

	@Test
	public void turnsTheOptionToPickGold()
	{
		screen.look(PENDANT, Collections.emptyList(), i -> false);
		assertEquals("[Remove, Digsite, *fossil island]", menu("Remove", "Digsite", "Fossil Island").toString());
		assertEquals("[Wear, *rub]", menu("Wear", "Rub").toString());
		screen.look(null, Collections.emptyList(), i -> false);
		assertEquals("[Wear, Rub]", menu("Wear", "Rub").toString());
		clicks.found = Collections.singletonList(new RouteClickOverlay.Found("Yew birdhouse", null, null, "Reset"));
		assertEquals("[*reset]", menu("Reset").toString());
	}

	private static boolean pick(String way, String line)
	{
		return RouteScreenOverlay.names(line, Set.of(RouteScreenOverlay.place(way)));
	}

	@Test
	public void knowsThePlaceInTheListATeleportOpens()
	{
		assertTrue(pick("Digsite pendant: Fossil Island", "Fossil Island"));
		assertFalse(pick("Digsite pendant: Fossil Island", "Digsite"));
		assertTrue(pick("Skills necklace: Farming Guild", "<col=ff9040>Farming Guild.</col>"));
		assertTrue(pick("Xeric's talisman: 2. Xeric's Glade", "2: Xeric's Glade"));
		assertTrue(pick("Spirit tree to Port Sarim", "C: Port Sarim"));
		assertTrue(pick("Fairy ring CIR", "C I R"));
		assertFalse(pick("Fairy ring CIR", "C I S"));
		assertTrue(RouteScreenOverlay.names("2: Mushroom Meadow", Collections.singleton("Mushroom Meadow")));
	}

	@Test
	public void knowsTheItemThatTeleports()
	{
		assertTrue(RouteSteps.carries("Digsite pendant: Fossil Island", Collections.singleton("digsite pendant (5)")));
		assertTrue(RouteSteps.carries("Camelot tablet", Collections.singleton("Camelot teleport")));
		assertTrue(RouteSteps.carries("Quetzal: Kastori", Collections.singleton("Basic quetzal whistle")));
		assertFalse(RouteSteps.carries("Falador Teleport", Collections.singleton("Camelot teleport")));
	}

	@Test
	public void picksWhatToDoOnAPatchFromItsOptions()
	{
		assertEquals("Rake", RouteClickOverlay.toDo("Herb patch", new String[]{"Rake", null, "Inspect", "Guide"}, false));
		assertEquals("Plant", RouteClickOverlay.toDo("Herb patch", new String[]{null, "Inspect", "Guide"}, false));
		assertNull(RouteClickOverlay.toDo("Herbs", new String[]{"Inspect", "Guide"}, false));
		assertEquals("Pick", RouteClickOverlay.toDo("Herbs", new String[]{"Pick", "Inspect"}, false));
		assertEquals("Reset", RouteClickOverlay.toDo("Yew birdhouse", new String[]{"Interact", "Empty", "Reset"}, true));
		assertEquals("Build", RouteClickOverlay.toDo("Space", new String[]{"Build"}, true));
		assertNull(RouteClickOverlay.toDo("Space", new String[]{null}, true));
	}
}
