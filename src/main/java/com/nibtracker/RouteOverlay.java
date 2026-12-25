package com.nibtracker;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.List;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.MenuAction;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * The box on the game screen while a place from the website is being shown: where to, how far, and the step to do now; or a
 * farm run, a stop at a time. Compact is that step on one line, Detailed adds what comes after and how far along they are.
 * Shift and right-click clears it or goes on to the next stop; Alt-drag moves it. SentRoute works it out once a tick; this
 * only draws it.
 */
@Singleton
class RouteOverlay extends Overlay
{
	/* The widest a compact line's text gets before it wraps. */
	private static final int COMPACT_TEXT = 190;

	/** What's shown: a heading with something on its right, the lines, and how many steps or stops of the total are done. */
	private static final class Shown
	{
		String heading;
		String right = "";
		List<RouteSteps.Line> lines = Collections.emptyList();
		String after = "";
		boolean there;
		int done;
		int total;
		String step = "";
		BufferedImage icon;
	}

	private final NibTrackerConfig config;
	private final ItemManager items;
	private volatile Shown shown;
	private Runnable next = () -> { };
	/* Whether the menu offers the next stop. */
	private boolean stops;
	/* The place its picture was last looked up for. */
	private String iconFor = "";
	private BufferedImage icon;

	@Inject
	RouteOverlay(NibTrackerPlugin plugin, NibTrackerConfig config, ItemManager items)
	{
		super(plugin);
		this.config = config;
		this.items = items;
		setPosition(OverlayPosition.TOP_LEFT);
	}

	/** What Clear on the box does. */
	void onClear(Runnable clear)
	{
		removeMenuEntry(MenuAction.RUNELITE_OVERLAY, "Clear", "Nib Tracker route");
		addMenuEntry(MenuAction.RUNELITE_OVERLAY, "Clear", "Nib Tracker route", e -> clear.run());
	}

	/** What Next stop on the box does, while it shows a farm run. */
	void onNext(Runnable next)
	{
		this.next = next;
	}

	private void offerNext(boolean on)
	{
		if (on != stops)
		{
			stops = on;
			if (on)
			{
				addMenuEntry(MenuAction.RUNELITE_OVERLAY, "Next stop", "Nib Tracker route", e -> next.run());
			}
			else
			{
				removeMenuEntry(MenuAction.RUNELITE_OVERLAY, "Next stop", "Nib Tracker route");
			}
		}
	}

	/** A farm run: the stop they're on, how many are done, what to do and what comes after. */
	void run(String name, String stop, String count, List<RouteSteps.Line> lines, String after)
	{
		offerNext(true);
		RouteProgress p = RouteProgress.run(name, stop, count, lines);
		Shown s = new Shown();
		s.heading = stop;
		s.right = p.total == 0 ? count : Math.min(p.done + 1, p.total) + " of " + p.total;
		s.lines = lines;
		s.after = after;
		s.done = p.done;
		s.total = p.total;
		s.step = p.step;
		s.icon = icon(stop, ItemID.UNIDENTIFIED_RANARR);
		shown = s;
	}

	void show(String name, String left, List<RouteSteps.Line> lines)
	{
		offerNext(false);
		RouteProgress p = RouteProgress.route(name, lines);
		Shown s = new Shown();
		s.heading = name;
		s.right = left;
		s.lines = lines;
		s.done = p.done;
		s.total = p.total;
		s.step = p.step;
		s.icon = icon(name, 0);
		shown = s;
	}

	/** In place of the steps once the player is there: green, so it doesn't pass unseen. */
	void there(String text, String next)
	{
		offerNext(false);
		Shown s = new Shown();
		s.heading = text;
		s.after = next == null ? "" : next;
		s.there = true;
		s.icon = icon;
		shown = s;
	}

	void hide()
	{
		offerNext(false);
		shown = null;
	}

	/* The place's picture: its boss's pet, or the item given, or Nib Tracker's own. */
	private BufferedImage icon(String place, int fallback)
	{
		if (!place.equals(iconFor))
		{
			int boss = BossIcon.item(place), item = boss > 0 ? boss : fallback;
			icon = item > 0 ? items.getImage(item) : GoalsPanel.LOGO;
			iconFor = place;
		}
		return icon;
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		Shown s = shown;
		if (s == null)
		{
			return null;
		}
		int size = config.overlaySize().px;
		g.setFont(GameBox.font(size));
		return s.there ? there(g, s, size) : config.overlayStyle() == NibTrackerConfig.OverlayStyle.COMPACT ? compact(g, s, size) : detailed(g, s, size);
	}

	private static Dimension there(Graphics2D g, Shown s, int size)
	{
		FontMetrics fm = g.getFontMetrics();
		int x = GameBox.textX(size), line = fm.getAscent() + 4, base = (GameBox.row(size) + fm.getAscent()) / 2 - 1;
		int w = x + Math.max(fm.stringWidth(s.heading), fm.stringWidth(s.after)) + GameBox.PAD;
		int h = GameBox.row(size) + (s.after.isEmpty() ? 0 : line);
		GameBox.box(g, 0, 0, w, h);
		picture(g, s, size);
		GameBox.text(g, s.heading, x, base, Look.GOOD);
		if (!s.after.isEmpty())
		{
			GameBox.text(g, s.after, x, base + line, GameBox.MUTED);
		}
		return new Dimension(w, h);
	}

	/** The step to do now on one line (more when it's long), with how far it is or which stop it's for on its right. */
	private static Dimension compact(Graphics2D g, Shown s, int size)
	{
		FontMetrics fm = g.getFontMetrics();
		List<String> step = GameBox.wrap(fm, s.step.isEmpty() ? s.heading : s.step, COMPACT_TEXT);
		int x = GameBox.textX(size), line = fm.getAscent() + 4, base = (GameBox.row(size) + fm.getAscent()) / 2 - 1;
		int text = step.stream().mapToInt(fm::stringWidth).max().orElse(0), right = fm.stringWidth(s.right);
		int w = x + text + 10 + right + GameBox.PAD, h = GameBox.row(size) + (step.size() - 1) * line;
		GameBox.box(g, 0, 0, w, h);
		picture(g, s, size);
		for (int i = 0; i < step.size(); i++)
		{
			GameBox.text(g, step.get(i), x, base + i * line, Look.FLAME);
		}
		GameBox.text(g, s.right, w - GameBox.PAD - right, base, GameBox.MUTED);
		return new Dimension(w, h);
	}

	/**
	 * The place, how far it is or which stop of the run it is; the step to do now and the one after; and a piece for each step
	 * or stop. Choices (which teleport to use) and the patches at a stop are all listed, the ones done with a tick.
	 */
	private static Dimension detailed(Graphics2D g, Shown s, int size)
	{
		FontMetrics fm = g.getFontMetrics();
		int w = GameBox.width(size), x = GameBox.textX(size), room = w - x - GameBox.PAD, line = fm.getAscent() + 4;
		boolean all = s.lines.stream().noneMatch(l -> RouteProgress.numbered(l.text));
		// First how tall it is, for the box behind it, then the drawing itself.
		int h = lines(null, fm, s, all, x, room, line, w) + (s.total > 1 ? 14 : 8);
		GameBox.box(g, 0, 0, w, h);
		picture(g, s, size);
		int right = fm.stringWidth(s.right);
		GameBox.text(g, GameBox.fit(fm, s.heading, room - right - 6), x, 6 + fm.getAscent(), Look.FG);
		GameBox.text(g, s.right, w - GameBox.PAD - right, 6 + fm.getAscent(), GameBox.MUTED);
		lines(g, fm, s, all, x, room, line, w);
		if (s.total > 1)
		{
			GameBox.pieces(g, x, h - 9, room, s.done, s.total);
		}
		return new Dimension(w, h);
	}

	/** Draws the lines under the heading (or only measures them, with no graphics), and returns the last one's baseline. */
	private static int lines(Graphics2D g, FontMetrics fm, Shown s, boolean all, int x, int room, int line, int w)
	{
		int y = 6 + fm.getAscent() + 2;
		boolean passed = false, then = false;
		for (RouteSteps.Line l : s.lines)
		{
			boolean after = passed && !l.done;
			if (!all && (l.done || then))
			{
				continue;
			}
			String text = RouteProgress.unnumbered(l.text);
			for (String part : GameBox.wrap(fm, !all && after ? "Then: " + text : text, all && l.done ? room - 14 : room))
			{
				y += line;
				draw(g, part, x, y, l.now ? Look.FLAME : l.done || !all ? GameBox.MUTED : Look.FG);
			}
			if (all && l.done && g != null)
			{
				GameBox.tick(g, w - GameBox.PAD - 12, y - 10);
			}
			then |= after;
			passed |= l.now;
		}
		if (!s.after.isEmpty())
		{
			y += line;
			draw(g, GameBox.fit(fm, s.after, room), x, y, GameBox.MUTED);
		}
		return y;
	}

	private static void draw(Graphics2D g, String text, int x, int y, Color colour)
	{
		if (g != null)
		{
			GameBox.text(g, text, x, y, colour);
		}
	}

	private static void picture(Graphics2D g, Shown s, int size)
	{
		int box = GameBox.rowIcon(size);
		Look.image(g, s.icon, 5, (GameBox.row(size) - box) / 2.0, box, 1);
	}
}
