package com.nibtracker;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.inject.Inject;
import javax.inject.Singleton;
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
import net.runelite.client.util.Text;

/**
 * An outline round what to click next on the way to a place from the website, with the option to pick over it. It only
 * draws: the player's clicks and menus are left as they are. It looks once a tick, at the few tiles round each place the
 * website named, and only while a route is on, so never in the fight a route leads to.
 */
@Singleton
class RouteClickOverlay extends Overlay
{
	private static final Color GOLD = new Color(0xFF, 0xC8, 0x3D);
	/* How far from the player to look, and round the website's tile: an object covers more than one, and people wander. */
	private static final int VIEW = 25, ROUND = 3, WANDER = 8;

	private static final class Found
	{
		final NPC npc;
		final TileObject object;
		final String option;

		Found(NPC npc, TileObject object, String option)
		{
			this.npc = npc;
			this.object = object;
			this.option = option;
		}
	}

	private final Client client;
	private final ModelOutlineRenderer outlines;
	private List<Found> found = Collections.emptyList();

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
			for (WorldPoint at : WorldPoint.toLocalInstance(client.getTopLevelWorldView(), c.at))
			{
				if (at.distanceTo(me.getWorldLocation()) <= VIEW)
				{
					Found f = find(c, at);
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
			.filter(n -> names.stream().anyMatch(want -> want.equalsIgnoreCase(Text.removeTags(n.getName()).replace('\u00a0', ' '))))
			.map(n -> WorldPoint.fromLocalInstance(client, n.getLocalLocation()))
			.findFirst().orElse(null);
	}

	/** What's outlined now, for the tests. */
	List<String> outlined()
	{
		return found.stream().filter(this::still).map(f -> (f.npc != null ? "npc " : "object " + f.object.getId() + " ") + f.option).collect(Collectors.toList());
	}

	/** Whether it can be drawn: someone can leave, or the map change, between two looks, and drawing them then fails. */
	private boolean still(Found f)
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
				best = new Found(n, null, option(c, is.getActions()));
				most = fit;
				nearest = far;
			}
		}
		LocalPoint middle = LocalPoint.fromWorld(view, at);
		if (middle == null)
		{
			return best;
		}
		Tile[][] tiles = view.getScene().getTiles()[at.getPlane()];
		for (int dx = -ROUND; dx <= ROUND; dx++)
		{
			for (int dy = -ROUND; dy <= ROUND; dy++)
			{
				int x = middle.getSceneX() + dx, y = middle.getSceneY() + dy, far = Math.max(Math.abs(dx), Math.abs(dy));
				Tile t = x < 0 || y < 0 || x >= Constants.SCENE_SIZE || y >= Constants.SCENE_SIZE ? null : tiles[x][y];
				for (TileObject o : t == null ? Collections.<TileObject>emptyList() : objects(t))
				{
					ObjectComposition is = is(o);
					int fit = is == null ? 0 : c.fit(is.getName(), is.getActions());
					if (fit > most || fit > 0 && fit == most && far < nearest)
					{
						best = new Found(null, o, option(c, is.getActions()));
						most = fit;
						nearest = far;
					}
				}
			}
		}
		return best;
	}

	private static List<TileObject> objects(Tile t)
	{
		List<TileObject> out = new ArrayList<>();
		Stream.concat(Stream.of(t.getGameObjects()), Stream.of(t.getWallObject(), t.getDecorativeObject(), t.getGroundObject()))
			.filter(Objects::nonNull)
			.forEach(out::add);
		return out;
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
		return Stream.of(actions).filter(Objects::nonNull).filter(a -> a.toLowerCase(Locale.ROOT).equals(c.option)).findFirst().orElse(null);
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
