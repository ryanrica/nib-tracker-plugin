package com.nibtracker;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import net.runelite.client.util.ImageUtil;

/**
 * A place the player sent from the website, shown in game. Shortest Path's message for other plugins (Reimagined World Map
 * listens to it too) asks them to plan the way there from where the player stands; without either, a hint arrow points at
 * it. A pin marks it on the world map either way. With both on, each would draw a route of its own, so in game only the
 * one that Reimagined World Map is set to plan with is drawn; its own map still adds Shortest Path's, dashed, whatever
 * is asked here. The website's steps for the way show in a box on the game screen. Client thread only.
 */
@Singleton
class SentRoute
{
	/* https://github.com/Skretzo/shortest-path/blob/master/docs/Cross-plugin-communication.md */
	private static final String PLANNER = "shortestpath";
	private static final String SHORTEST_PATH = "Shortest Path", REIMAGINED = "Reimagined World Map";
	/* Reimagined World Map's settings: https://github.com/Maiz19/reimagined-world-map */
	private static final String REIMAGINED_GROUP = "hdmapreforged";
	/* What Shortest Path draws of a route: the same page's setting overrides, which last until a clear. */
	private static final List<String> DRAWN = Arrays.asList("drawMap", "drawMinimap", "drawTiles", "showTransportInfo", "showTeleportPulse",
		"showBankPickupInfo", "highlightBankPickupItems", "highlightInventoryItems", "highlightSpellbookSpells");
	/* Close enough to have arrived, in tiles. */
	private static final int ARRIVED = 5;

	private final Client client;
	private final EventBus eventBus;
	private final WorldMapPointManager mapPoints;
	private final PluginManager pluginManager;
	private final ConfigManager configManager;
	private final ItemManager itemManager;
	private final RouteOverlay overlay;
	private final NibTrackerConfig config;

	private WorldPoint to;
	private RouteSteps steps;
	/* What to do at the place the player last arrived at. */
	private String next;
	private WorldMapPoint pin;
	/* Whether this plugin points the way itself, as no planner is on. */
	private boolean arrow;
	/* Whether Shortest Path was asked not to draw. */
	private boolean quiet;

	@Inject
	SentRoute(Client client, EventBus eventBus, WorldMapPointManager mapPoints, PluginManager pluginManager, ConfigManager configManager,
		ItemManager itemManager, RouteOverlay overlay, NibTrackerConfig config)
	{
		this.client = client;
		this.eventBus = eventBus;
		this.mapPoints = mapPoints;
		this.pluginManager = pluginManager;
		this.configManager = configManager;
		this.itemManager = itemManager;
		this.overlay = overlay;
		this.config = config;
	}

	/** Shows the way to a place, in place of the last one. True when a map plugin is on to plan the route. */
	boolean show(String name, WorldPoint place, List<RouteSteps.Way> ways)
	{
		unmark();
		to = place;
		pin = WorldMapPoint.builder()
			.worldPoint(place)
			.image(pinImage())
			.name(name)
			.tooltip(name)
			.snapToEdge(true)
			.jumpOnClick(true)
			.build();
		mapPoints.add(pin);
		boolean shortest = on(SHORTEST_PATH), reimagined = on(REIMAGINED);
		arrow = !shortest && !reimagined;
		point();
		if (quiet)
		{
			eventBus.post(new PluginMessage(PLANNER, "clear"));
		}
		quiet = shortest && reimagined && reimaginedPlans();
		Map<String, Object> ask = new HashMap<>();
		ask.put("target", place);
		if (quiet)
		{
			ask.put("config", DRAWN.stream().collect(Collectors.toMap(k -> k, k -> false)));
		}
		eventBus.post(new PluginMessage(PLANNER, "path", ask));
		steps = new RouteSteps(name, place, ways, arrow ? "Follow the yellow arrow, or the pin on your world map." : "Follow the route your map plugin draws.");
		box();
		return !arrow;
	}

	/** True on the tick the player arrives: the marks come down. A planner clears its own path, but not what it was asked not to draw. */
	boolean tick()
	{
		if (to == null)
		{
			return false;
		}
		WorldPoint me = here();
		if (me != null && me.distanceTo(to) <= ARRIVED)
		{
			next = steps.last();
			unmark();
			if (quiet)
			{
				quiet = false;
				eventBus.post(new PluginMessage(PLANNER, "clear"));
			}
			return true;
		}
		point();
		box();
		return false;
	}

	/** What to do now, once tick() has said the player arrived: the website's last step, or null when it has none. */
	String next()
	{
		return next;
	}

	void clear()
	{
		if (to != null)
		{
			unmark();
			quiet = false;
			eventBus.post(new PluginMessage(PLANNER, "clear"));
		}
	}

	/* The steps on the game screen, unless the player turned them off. */
	private void box()
	{
		if (!config.routeSteps())
		{
			box(null, null, null);
			return;
		}
		WorldPoint me = here();
		box(steps.name, steps.left(me), steps.lines(me, carried()));
	}

	void box(String name, String left, List<RouteSteps.Line> lines)
	{
		if (name == null)
		{
			overlay.hide();
		}
		else
		{
			overlay.show(name, left, lines);
		}
	}

	/* The arrow is shared with the game (one at a time), so it's only set when there is none. */
	private void point()
	{
		if (arrow && !client.hasHintArrow())
		{
			client.setHintArrow(to);
		}
	}

	private void unmark()
	{
		if (to == null)
		{
			return;
		}
		mapPoints.remove(pin);
		box(null, null, null);
		steps = null;
		if (arrow && client.hasHintArrow() && to.equals(client.getHintArrowPoint()))
		{
			client.clearHintArrow();
		}
		to = null;
		pin = null;
		arrow = false;
	}

	boolean on(String plugin)
	{
		return pluginManager.getPlugins().stream().anyMatch(p -> plugin.equals(p.getName()) && pluginManager.isPluginEnabled(p));
	}

	/** Whether Reimagined World Map plans routes itself (its default) and follows the ones other plugins ask for (also on by default). */
	private boolean reimaginedPlans()
	{
		return !"SHORTEST_PATH".equals(setting("routePlanner")) && !"false".equals(setting("routeFollowPlugins"));
	}

	String setting(String key)
	{
		return configManager.getConfiguration(REIMAGINED_GROUP, key);
	}

	/** Where the player is, on the main map even inside an instance; null before they're in the world. */
	WorldPoint here()
	{
		Player me = client.getLocalPlayer();
		return me == null ? null : WorldPoint.fromLocalInstance(client, me.getLocalLocation());
	}

	/** The names of what the player holds and wears. */
	Collection<String> carried()
	{
		return Stream.of(InventoryID.INV, InventoryID.WORN)
			.map(client::getItemContainer)
			.filter(Objects::nonNull)
			.flatMap(c -> Arrays.stream(c.getItems()))
			.filter(i -> i.getId() > 0)
			.map(i -> itemManager.getItemComposition(i.getId()).getName())
			.collect(Collectors.toSet());
	}

	private static BufferedImage pinImage()
	{
		return ImageUtil.resizeImage(ImageUtil.loadImageResource(SentRoute.class, "goals_icon.png"), 20, 20, true);
	}
}
