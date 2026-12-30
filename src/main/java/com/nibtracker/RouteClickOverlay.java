package com.nibtracker;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;
import net.runelite.client.ui.overlay.outline.ModelOutlineRenderer;

/**
 * An outline round what to click next on the way to a place from the website, with the option to pick over it. It only
 * draws: the player's clicks and menus are left as they are. It looks once a tick, at the few tiles round each place the
 * website named, and only while a route is on, so never in the fight a route leads to.
 */
@Singleton
class RouteClickOverlay extends Overlay
{
	static final Color GOLD = new Color(0xFF, 0xC8, 0x3D);
	/* How far from the player to look, and round the website's tile: an object covers more than one, and people wander. */
	private static final int VIEW = 25, ROUND = 3, WANDER = 8;
	/* How far a patch can be from where its stop is. */
	private static final int PATCH = 20;
	/* What a bird house offers, the one to pick first; of a patch's options, those that do nothing to it. */
	private static final List<String> HOUSE = Arrays.asList("reset", "empty", "build", "seeds", "interact"), IDLE = Arrays.asList("inspect", "guide");

	/** What's outlined: someone or something, what it's called, and the option to pick. */
	@RequiredArgsConstructor
	static final class Found
	{
		final String name;
		final NPC npc;
		final TileObject object;
		final String option;
	}

	private final Client client;
	private final ModelOutlineRenderer outlines;
	List<Found> found = Collections.emptyList();
	/* The farm patches and bird houses in view, by where the game keeps each, and where they were looked for from. */
	private Map<Integer, List<TileObject>> patches = Collections.emptyMap();
	private Object looked;

	@Inject
	RouteClickOverlay(Client client, ModelOutlineRenderer outlines)
	{
		this.client = client;
		this.outlines = outlines;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	/** Finds what to outline for the next tick's frames. Client thread. */
	void look(List<RouteClick> clicks)
	{
		Player me = client.getLocalPlayer();
		if (clicks.isEmpty() || me == null)
		{
			found = Collections.emptyList();
			return;
		}
		List<Found> now = new ArrayList<>();
		for (RouteClick c : clicks)
		{
			for (WorldPoint at : c.at == null ? Collections.singleton(me.getWorldLocation()) : WorldPoint.toLocalInstance(client.getTopLevelWorldView(), c.at))
			{
				if (at.distanceTo(me.getWorldLocation()) <= VIEW)
				{
					Found f = c.var == 0 ? find(c, at) : patch(c.var, at, me.getWorldLocation());
					if (f != null)
					{
						now.add(f);
					}
				}
			}
		}
		found = now;
	}

	/** Where someone by one of these names is, on the main map even inside an instance; null when none is in view. */
	WorldPoint seen(Collection<String> names)
	{
		return client.getTopLevelWorldView().npcs().stream()
			.filter(n -> n != null && n.getName() != null)
			.filter(n -> names.stream().anyMatch(want -> RouteClick.plain(want).equals(RouteClick.plain(n.getName()))))
			.map(n -> WorldPoint.fromLocalInstance(client, n.getLocalLocation()))
			.findFirst().orElse(null);
	}

	/** Whether it can be drawn: someone can leave, or the map change, between two looks, and drawing them then fails. */
	boolean still(Found f)
	{
		return f.npc == null || client.getTopLevelWorldView().npcs().byIndex(f.npc.getIndex()) == f.npc;
	}

	private Found find(RouteClick c, WorldPoint at)
	{
		WorldView view = client.getTopLevelWorldView();
		Found best = null;
		int most = 0, nearest = 0;
		for (NPC n : view.npcs())
		{
			NPCComposition is = n == null ? null : n.getTransformedComposition();
			/* A person is only ever meant by name: "Enter" or "Travel" alone could be anyone's. */
			int fit = is == null ? 0 : c.fit(is.getName(), is.getActions()), far = n == null ? 0 : n.getWorldLocation().distanceTo(at);
			if (fit >= 2 && far <= WANDER && (fit > most || fit == most && far < nearest))
			{
				best = new Found(is.getName(), n, null, option(c, is.getActions()));
				most = fit;
				nearest = far;
			}
		}
		for (TileObject o : round(at, c.at == null ? WANDER : ROUND))
		{
			ObjectComposition is = is(o);
			int fit = is == null ? 0 : c.fit(is.getName(), is.getActions()), far = o.getWorldLocation().distanceTo(at);
			if (fit > most || fit > 0 && fit == most && far < nearest)
			{
				best = new Found(is.getName(), null, o, option(c, is.getActions()));
				most = fit;
				nearest = far;
			}
		}
		return best;
	}

	/* A farm patch or a bird house, by where the game keeps it: other places use the same one, so the nearest to its stop. */
	private Found patch(int var, WorldPoint at, WorldPoint me)
	{
		Object from = Arrays.asList(me, client.getTopLevelWorldView().getBaseX(), client.getTopLevelWorldView().getBaseY());
		if (!from.equals(looked))
		{
			looked = from;
			patches = new HashMap<>();
			for (TileObject o : round(me, VIEW))
			{
				ObjectComposition is = client.getObjectDefinition(o.getId());
				if (is != null && is.getImpostorIds() != null)
				{
					patches.computeIfAbsent(is.getVarbitId() > 0 ? is.getVarbitId() : -is.getVarPlayerId(), v -> new ArrayList<>()).add(o);
				}
			}
		}
		TileObject o = patches.getOrDefault(var, Collections.emptyList()).stream().filter(p -> p.getWorldLocation().distanceTo(at) <= PATCH)
			.min(Comparator.comparingInt(p -> p.getWorldLocation().distanceTo(at))).orElse(null);
		ObjectComposition is = o == null ? null : is(o);
		String option = is == null || is.getName() == null ? null : toDo(is.getName(), is.getActions(), var < 0);
		return option == null ? null : new Found(is.getName(), null, o, option);
	}

	/** What to pick on a patch or a bird house from the options it has now, "Plant" on an empty patch, or null for nothing to do. */
	static String toDo(String name, String[] actions, boolean house)
	{
		List<String> has = Stream.of(actions).filter(Objects::nonNull).collect(Collectors.toList());
		if (house)
		{
			return HOUSE.stream().flatMap(want -> has.stream().filter(a -> RouteClick.plain(a).equals(want))).findFirst().orElse(null);
		}
		return has.stream().filter(a -> !IDLE.contains(RouteClick.plain(a))).findFirst()
			.orElse(RouteClick.plain(name).endsWith("patch") ? "Plant" : null);
	}

	/* Everything standing within some tiles of a place. */
	private List<TileObject> round(WorldPoint at, int tiles)
	{
		WorldView view = client.getTopLevelWorldView();
		LocalPoint middle = LocalPoint.fromWorld(view, at);
		if (middle == null)
		{
			return Collections.emptyList();
		}
		List<TileObject> out = new ArrayList<>();
		Tile[][] all = view.getScene().getTiles()[at.getPlane()];
		for (int x = Math.max(0, middle.getSceneX() - tiles); x <= Math.min(Constants.SCENE_SIZE - 1, middle.getSceneX() + tiles); x++)
		{
			for (int y = Math.max(0, middle.getSceneY() - tiles); y <= Math.min(Constants.SCENE_SIZE - 1, middle.getSceneY() + tiles); y++)
			{
				out.addAll(all[x][y] == null ? Collections.emptyList() : objects(all[x][y]));
			}
		}
		return out;
	}

	private static List<TileObject> objects(Tile t)
	{
		return Stream.<TileObject>concat(Stream.of(t.getGameObjects()), Stream.of(t.getWallObject(), t.getDecorativeObject(), t.getGroundObject()))
			.filter(Objects::nonNull)
			.collect(Collectors.toList());
	}

	/** What an object is right now: some change with the player's quests. */
	private ObjectComposition is(TileObject o)
	{
		ObjectComposition is = client.getObjectDefinition(o.getId());
		return is == null || is.getImpostorIds() == null ? is : is.getImpostor();
	}

	/** The option to pick as the game writes it, or null when it isn't there (Torfinn's Ungael, before the first trip). */
	private static String option(RouteClick c, String[] actions)
	{
		return Stream.of(actions).filter(Objects::nonNull).filter(a -> RouteClick.plain(a).equals(c.option)).findFirst().orElse(null);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		for (Found f : found)
		{
			if (!still(f))
			{
				continue;
			}
			Point text;
			if (f.npc != null)
			{
				outlines.drawOutline(f.npc, 3, GOLD, 2);
				text = f.option == null ? null : f.npc.getCanvasTextLocation(g, f.option, f.npc.getLogicalHeight() + 40);
			}
			else
			{
				outlines.drawOutline(f.object, 3, GOLD, 2);
				text = f.option == null ? null : f.object.getCanvasTextLocation(g, f.option, 0);
			}
			if (text != null)
			{
				OverlayUtil.renderTextLocation(g, text, f.option, GOLD);
			}
		}
		return null;
	}
}
