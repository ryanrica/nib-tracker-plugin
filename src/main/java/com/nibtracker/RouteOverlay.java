package com.nibtracker;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import net.runelite.api.MenuAction;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.AsyncBufferedImage;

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

	private static final String ROUTE = "Nib Tracker route";

	/** What's shown: a heading with something on its right, the steps, what comes after them, and how far along the player is (null once there). */
	@EqualsAndHashCode
	@RequiredArgsConstructor
	private static final class Shown
	{
		final String heading;
		final String right;
		final List<RouteSteps.Line> lines;
		final String after;
		final RouteProgress progress;
		final BufferedImage icon;
	}

	private final NibTrackerConfig config;
	private final ItemManager items;
	private volatile Shown shown;
	/* The box as last drawn, drawn again when it changes or its picture finishes loading. */
	private final Drawn drawn = new Drawn();
	private final AtomicInteger loaded = new AtomicInteger();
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
		removeMenuEntry(MenuAction.RUNELITE_OVERLAY, "Clear", ROUTE);
		addMenuEntry(MenuAction.RUNELITE_OVERLAY, "Clear", ROUTE, e -> clear.run());
	}

	/** What Next stop on the box does, while it shows a farm run. */
	void onNext(Runnable next)
	{
		this.next = next;
	}

	private void offerNext(boolean on)
	{
		if (on && !stops)
		{
			addMenuEntry(MenuAction.RUNELITE_OVERLAY, "Next stop", ROUTE, e -> next.run());
		}
		else if (!on && stops)
		{
			removeMenuEntry(MenuAction.RUNELITE_OVERLAY, "Next stop", ROUTE);
		}
		stops = on;
	}

	/** The way to a place, with how much is {@code left}, or a farm run's stop, with which one it is and what comes after. */
	void show(RouteProgress at, String left, List<RouteSteps.Line> lines, String after)
	{
		boolean run = at.run != null;
		offerNext(run);
		shown = new Shown(at.place, run ? Math.min(at.done + 1, at.total) + " of " + at.total : left, lines, after, at,
			icon(at.place, run ? ItemID.UNIDENTIFIED_RANARR : 0));
	}

	/** In place of the steps once the player is there: green, so it doesn't pass unseen. */
	void there(String text, String next)
	{
		offerNext(false);
		shown = new Shown(text, "", Collections.emptyList(), next == null ? "" : next, null, icon);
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
			if (icon instanceof AsyncBufferedImage)
			{
				((AsyncBufferedImage) icon).onLoaded(loaded::incrementAndGet);
			}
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
		NibTrackerConfig.OverlayStyle style = config.overlayStyle();
		return drawn.show(g, on -> draw(on, s, size, style), s, size, style, loaded.get());
	}

	private static Dimension draw(Graphics2D g, Shown s, int size, NibTrackerConfig.OverlayStyle style)
	{
		g.setFont(GameBox.font(size));
		if (s.progress == null)
		{
			return small(g, s, size, s.after.isEmpty() ? Collections.singletonList(s.heading) : Arrays.asList(s.heading, s.after), Look.GOOD, GameBox.MUTED);
		}
		if (style == NibTrackerConfig.OverlayStyle.DETAILED)
		{
			return detailed(g, s, size);
		}
		String step = s.progress.step.isEmpty() ? s.heading : s.progress.step;
		return small(g, s, size, GameBox.wrap(g.getFontMetrics(), step, COMPACT_TEXT), Look.FLAME, Look.FLAME);
	}

	/** Compact: a line of text, or more when it's long, with how far it is or which stop it's for on its right. */
	private static Dimension small(Graphics2D g, Shown s, int size, List<String> text, Color first, Color rest)
	{
		FontMetrics fm = g.getFontMetrics();
		int x = GameBox.textX(size), line = fm.getAscent() + 4, base = (GameBox.row(size) + fm.getAscent()) / 2 - 1;
		int right = fm.stringWidth(s.right), widest = text.stream().mapToInt(fm::stringWidth).max().orElse(0);
		int w = x + widest + (right == 0 ? 0 : 10 + right) + GameBox.PAD, h = GameBox.row(size) + (text.size() - 1) * line;
		GameBox.box(g, 0, 0, w, h);
		picture(g, s, size);
		for (int i = 0; i < text.size(); i++)
		{
			GameBox.text(g, text.get(i), x, base + i * line, i == 0 ? first : rest);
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
		int h = lines(null, fm, s, all, x, room, line, w) + (s.progress.total > 1 ? 14 : 8);
		GameBox.box(g, 0, 0, w, h);
		picture(g, s, size);
		int right = fm.stringWidth(s.right);
		GameBox.text(g, GameBox.fit(fm, s.heading, room - right - 6), x, 6 + fm.getAscent(), Look.FG);
		GameBox.text(g, s.right, w - GameBox.PAD - right, 6 + fm.getAscent(), GameBox.MUTED);
		lines(g, fm, s, all, x, room, line, w);
		if (s.progress.total > 1)
		{
			GameBox.pieces(g, x, h - 9, room, s.progress);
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
