package com.nibtracker;

import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Stroke;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Menu;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.ColorUtil;

/**
 * An outline in the game's own tabs and lists round what to click next on a route or a farm run: the teleport's item or
 * spell, the place in the list it opens, what to plant, and what to take from the seed vault. The option to pick turns gold in
 * the right-click menu. It only draws and colours: no option is added, moved or taken away. It looks once a tick.
 */
@Singleton
class RouteScreenOverlay extends Overlay
{
	private static final Stroke LINE = new BasicStroke(2);
	/* The lists a teleport opens: the chat box, a menu of its own, the mushtrees' and the fairy rings'. */
	private static final int[] LISTS = {InterfaceID.Chatmenu.OPTIONS, InterfaceID.Menu.LJ_LAYER1, InterfaceID.FossilMushtrees.CONTENT, InterfaceID.FairyringsLog.CONTENTS};
	private static final int[] WORN = {InterfaceID.Wornitems.SLOT0, InterfaceID.Wornitems.SLOT1, InterfaceID.Wornitems.SLOT2, InterfaceID.Wornitems.SLOT3,
		InterfaceID.Wornitems.SLOT5, InterfaceID.Wornitems.SLOT9, InterfaceID.Wornitems.SLOT12};
	/* A teleport item's option when it isn't the place itself. */
	private static final List<String> USE = Arrays.asList("teleport", "rub", "break", "commune", "invoke", "empty", "signal", "read");
	/* What a list puts before each place: "1. ", "A: ". */
	private static final Pattern KEY = Pattern.compile("^\\w{1,2}[.:]\\s+");
	/* The shortest name to look for inside a longer text. */
	private static final int WORD = 4;
	/* Any will do in a bird house, so only the cheap ones are pointed out. */
	private static final Pattern HOUSE_SEED = Pattern.compile("(barley|hammerstone|asgarnian|jute|yanillian|krandorian|wildblood|potato|onion|cabbage|tomato) seed");

	private final Client client;
	private final ItemManager itemManager;
	private final RouteClickOverlay clicks;
	private RouteSteps.Way use;
	private Set<String> places = Collections.emptySet();
	List<Rectangle> found = Collections.emptyList();

	@Inject
	RouteScreenOverlay(Client client, ItemManager itemManager, RouteClickOverlay clicks)
	{
		this.client = client;
		this.itemManager = itemManager;
		this.clicks = clicks;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	/**
	 * Finds what to outline until the next tick. Client thread. {@code use} is the teleport to use now, or null; {@code plants}
	 * picks out what the patches here are planted with, and {@code fetch} names what's wanted from the seed vault.
	 */
	void look(RouteSteps.Way use, List<RouteClick> toClick, Predicate<String> plants, Collection<String> fetch)
	{
		this.use = use;
		places = Stream.concat(toClick.stream().map(c -> c.pick).filter(Objects::nonNull), use == null ? Stream.empty() : Stream.of(place(use.name))).collect(Collectors.toSet());
		List<Widget> out = new ArrayList<>();
		if (use != null && !inTab(out, InterfaceID.Inventory.ITEMS, InterfaceID.Toplevel.STONE3, InterfaceID.ToplevelOsrsStretch.STONE3, InterfaceID.ToplevelPreEoc.STONE3, this::teleports)
			&& !worn(out))
		{
			inTab(out, InterfaceID.MagicSpellbook.SPELLLAYER, InterfaceID.Toplevel.STONE6, InterfaceID.ToplevelOsrsStretch.STONE6, InterfaceID.ToplevelPreEoc.STONE6,
				w -> w.getName() != null && RouteClick.plain(w.getName()).equals(RouteClick.plain(use.name.split(":")[0])));
		}
		Set<String> options = clicks.found.stream().map(f -> f.option).filter(Objects::nonNull).map(RouteClick::plain).collect(Collectors.toSet());
		if (options.contains("plant") || options.contains("build") || options.contains("seeds"))
		{
			boolean seeds = options.contains("seeds");
			inTab(out, InterfaceID.Inventory.ITEMS, InterfaceID.Toplevel.STONE3, InterfaceID.ToplevelOsrsStretch.STONE3, InterfaceID.ToplevelPreEoc.STONE3,
				w -> seeds ? HOUSE_SEED.matcher(RouteClick.plain(item(w))).matches() : plants.test(item(w)));
		}
		if (!places.isEmpty())
		{
			for (int list : LISTS)
			{
				parts(client.getWidget(list)).filter(w -> w.getText() != null && names(w.getText(), places)).forEach(out::add);
			}
		}
		if (!fetch.isEmpty())
		{
			parts(client.getWidget(InterfaceID.SeedVault.OBJ_LIST)).filter(w -> fetch.contains(item(w))).forEach(out::add);
		}
		found = out.stream().map(RouteScreenOverlay::shown).filter(r -> !r.isEmpty()).collect(Collectors.toList());
	}

	/* Adds what's wanted in a side tab, or the tab's own button while another is open. False when it isn't in there. */
	private boolean inTab(List<Widget> out, int tab, int fixed, int stretch, int preEoc, Predicate<Widget> wanted)
	{
		Widget items = client.getWidget(tab);
		List<Widget> has = items == null ? Collections.emptyList() : all(items).filter(wanted).collect(Collectors.toList());
		if (!has.isEmpty() && items.isHidden())
		{
			Stream.of(fixed, stretch, preEoc).map(client::getWidget).filter(w -> w != null && !w.isHidden()).forEach(out::add);
		}
		else
		{
			out.addAll(has);
		}
		return !has.isEmpty();
	}

	private boolean worn(List<Widget> out)
	{
		boolean any = false;
		for (int slot : WORN)
		{
			any |= inTab(out, slot, InterfaceID.Toplevel.STONE4, InterfaceID.ToplevelOsrsStretch.STONE4, InterfaceID.ToplevelPreEoc.STONE4, this::teleports);
		}
		return any;
	}

	private boolean teleports(Widget w)
	{
		return RouteSteps.carries(use.name, Collections.singleton(item(w)));
	}

	private String item(Widget w)
	{
		return w.getItemId() <= 0 ? "" : name(w.getItemId());
	}

	String name(int item)
	{
		return itemManager.getItemComposition(item).getMembersName();
	}

	private static Stream<Widget> parts(Widget w)
	{
		return w == null || w.isHidden() ? Stream.empty() : all(w).filter(p -> !p.isHidden());
	}

	/* A widget and everything in it. */
	private static Stream<Widget> all(Widget w)
	{
		return Stream.concat(Stream.of(w), Stream.of(w.getStaticChildren(), w.getDynamicChildren(), w.getNestedChildren())
			.filter(Objects::nonNull).flatMap(Arrays::stream).filter(Objects::nonNull).flatMap(RouteScreenOverlay::all));
	}

	/* Where it is on the screen, less what has been scrolled out of the list it's in. */
	private static Rectangle shown(Widget w)
	{
		Widget in = w.getParent();
		return in == null || in.getScrollHeight() <= in.getHeight() ? w.getBounds() : w.getBounds().intersection(in.getBounds());
	}

	/** The place a teleport's name ends with: "Fossil Island" for "Digsite pendant: Fossil Island", "CIR" for "Fairy ring CIR". */
	static String place(String way)
	{
		int colon = way.indexOf(": ");
		return KEY.matcher(colon < 0 ? way.replaceFirst("^(Fairy ring|Spirit tree to) ", "") : way.substring(colon + 2)).replaceFirst("");
	}

	/** Whether a line of a list is one of these places. */
	static boolean names(String line, Set<String> places)
	{
		String is = KEY.matcher(RouteClick.plain(line)).replaceFirst("");
		return places.stream().map(RouteClick::plain).anyMatch(p -> is.replace(" ", "").equals(p.replace(" ", "")) || p.length() >= WORD && is.contains(p));
	}

	@Subscribe
	public void onMenuOpened(MenuOpened e)
	{
		if (use == null && clicks.found.isEmpty())
		{
			return;
		}
		Set<String> things = clicks.found.stream().filter(f -> f.option != null).map(f -> RouteClick.plain(f.option + " " + f.name)).collect(Collectors.toSet());
		List<MenuEntry> all = new ArrayList<>();
		for (MenuEntry m : e.getMenuEntries())
		{
			Menu more = m.getSubMenu();
			all.add(m);
			all.addAll(more == null ? Collections.emptyList() : Arrays.asList(more.getMenuEntries()));
		}
		List<MenuEntry> items = all.stream().filter(m -> use != null && (m.getItemId() > 0 || m.getWidget() != null) && teleports(m)).collect(Collectors.toList());
		Set<MenuEntry> pick = items.stream().filter(m -> names(m.getOption(), places)).collect(Collectors.toCollection(HashSet::new));
		if (pick.isEmpty())
		{
			items.stream().filter(m -> USE.contains(RouteClick.plain(m.getOption()))).forEach(pick::add);
		}
		all.stream().filter(m -> things.contains(RouteClick.plain(m.getOption() + " " + m.getTarget()))).forEach(pick::add);
		pick.forEach(m -> m.setOption(ColorUtil.wrapWithColorTag(m.getOption(), RouteClickOverlay.GOLD)));
	}

	private boolean teleports(MenuEntry m)
	{
		return RouteSteps.carries(use.name, Collections.singleton(RouteClick.plain(m.getTarget())));
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		g.setColor(RouteClickOverlay.GOLD);
		g.setStroke(LINE);
		for (Rectangle r : found)
		{
			g.draw(r);
		}
		return null;
	}
}
