package com.nibtracker;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import net.runelite.client.util.ImageUtil;

/**
 * A place the player sent from the website, shown in game. Shortest Path's message for other plugins (Reimagined World Map
 * listens to it too) asks them to plan the way there from where the player stands; without either, a hint arrow points at
 * it. A pin marks it on the world map either way. Client thread only.
 */
@Singleton
class SentRoute
{
	/* https://github.com/Skretzo/shortest-path/blob/master/docs/Cross-plugin-communication.md */
	private static final String PLANNER = "shortestpath";
	private static final List<String> PLANNERS = Arrays.asList("Shortest Path", "Reimagined World Map");
	/* Close enough to have arrived, in tiles. */
	private static final int ARRIVED = 5;

	private final Client client;
	private final EventBus eventBus;
	private final WorldMapPointManager mapPoints;
	private final PluginManager pluginManager;

	private WorldPoint to;
	private WorldMapPoint pin;
	/* Whether this plugin points the way itself, as no planner is on. */
	private boolean arrow;

	@Inject
	SentRoute(Client client, EventBus eventBus, WorldMapPointManager mapPoints, PluginManager pluginManager)
	{
		this.client = client;
		this.eventBus = eventBus;
		this.mapPoints = mapPoints;
		this.pluginManager = pluginManager;
	}

	/** Shows the way to a place, in place of the last one. True when a map plugin is on to plan the route. */
	boolean show(String name, WorldPoint place)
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
		boolean planned = plannerOn();
		arrow = !planned;
		point();
		eventBus.post(new PluginMessage(PLANNER, "path", Collections.singletonMap("target", place)));
		return planned;
	}

	/** True on the tick the player arrives: the marks come down, and a planner clears its own path. */
	boolean tick()
	{
		if (to == null)
		{
			return false;
		}
		WorldPoint me = here();
		if (me != null && me.distanceTo(to) <= ARRIVED)
		{
			unmark();
			return true;
		}
		point();
		return false;
	}

	void clear()
	{
		if (to != null)
		{
			unmark();
			eventBus.post(new PluginMessage(PLANNER, "clear"));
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
		if (arrow && client.hasHintArrow() && to.equals(client.getHintArrowPoint()))
		{
			client.clearHintArrow();
		}
		to = null;
		pin = null;
		arrow = false;
	}

	boolean plannerOn()
	{
		return pluginManager.getPlugins().stream()
			.anyMatch(p -> PLANNERS.contains(p.getName()) && pluginManager.isPluginEnabled(p));
	}

	/** Where the player is, on the main map even inside an instance; null before they're in the world. */
	WorldPoint here()
	{
		Player me = client.getLocalPlayer();
		return me == null ? null : WorldPoint.fromLocalInstance(client, me.getLocalLocation());
	}

	private static BufferedImage pinImage()
	{
		return ImageUtil.resizeImage(ImageUtil.loadImageResource(SentRoute.class, "goals_icon.png"), 20, 20, true);
	}
}
