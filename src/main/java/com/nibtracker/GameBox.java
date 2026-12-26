package com.nibtracker;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.util.List;
import net.runelite.client.ui.FontManager;

/** What the boxes on the game screen (goals, and the way to a place) are drawn with: a dark see-through box and the game's own font. */
final class GameBox
{
	static final Color MUTED = new Color(0xC4C1BE);
	private static final Color BACK = new Color(0, 0, 0, 150);
	private static final Color EDGE = new Color(255, 255, 255, 26);
	private static final Color TRACK = new Color(255, 255, 255, 45);
	/* Between a box's edge and its text, and what a line of small text takes up. */
	static final int PAD = 8;
	static final int LINE = 13;
	private static final int BAR = 2;

	private GameBox()
	{
	}

	/* How the parts grow with the size in the settings. Small, the default, is a 40px square and a 27px row. */

	static int square(int size)
	{
		return size + 20;
	}

	static int row(int size)
	{
		return size + 7;
	}

	static int rowIcon(int size)
	{
		return size - 3;
	}

	static int width(int size)
	{
		return 104 + size * 4;
	}

	/** Where a row's text starts. */
	static int textX(int size)
	{
		return size + PAD;
	}

	static Font font(int size)
	{
		return size >= NibTrackerConfig.OverlaySize.LARGE.px ? FontManager.getRunescapeFont() : FontManager.getRunescapeSmallFont();
	}

	static void box(Graphics2D g, int x, int y, int w, int h)
	{
		smooth(g, () -> Look.box(g, x, y, w, h, 5, BACK, EDGE));
	}

	static void tick(Graphics2D g, int x, int y)
	{
		smooth(g, () -> Look.mark(g, Look.Mark.DONE, x, y, Look.GOOD));
	}

	/* The shapes with soft edges; the game's own font stays sharp. */
	private static void smooth(Graphics2D g, Runnable draw)
	{
		Object before = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		draw.run();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, before == null ? RenderingHints.VALUE_ANTIALIAS_DEFAULT : before);
	}

	static void text(Graphics2D g, String text, int x, int baseline, Color colour)
	{
		g.setColor(Color.BLACK);
		g.drawString(text, x + 1, baseline + 1);
		g.setColor(colour);
		g.drawString(text, x, baseline);
	}

	/** Text cut to fit a width, ending ".." when it's cut. */
	static String fit(FontMetrics fm, String text, int width)
	{
		return Look.cut(fm::stringWidth, text, width, "..");
	}

	static List<String> wrap(FontMetrics fm, String text, int width)
	{
		return Look.wrap(fm::stringWidth, text, width);
	}

	static void bar(Graphics2D g, int x, int y, int w, double value)
	{
		g.setColor(TRACK);
		g.fillRect(x, y, w, BAR);
		g.setPaint(Look.lava(x, w));
		g.fill(new Rectangle2D.Double(x, y, w * Math.max(0, Math.min(1, value)), BAR));
	}

	/** One piece for each step or stop: those behind you in green, the one you're on, and the rest. */
	static void pieces(Graphics2D g, int x, int y, int w, RouteProgress at)
	{
		Look.pieces(g, x, y, w, BAR, 0, TRACK, at);
	}
}
