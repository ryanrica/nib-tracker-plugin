package com.nibtracker;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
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
		Object before = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		Look.box(g, x, y, w, h, 5, BACK, EDGE);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, before == null ? RenderingHints.VALUE_ANTIALIAS_DEFAULT : before);
	}

	static void tick(Graphics2D g, int x, int y)
	{
		Object before = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		Look.mark(g, Look.Mark.DONE, x, y, Look.GOOD);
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
		if (fm.stringWidth(text) <= width)
		{
			return text;
		}
		String t = text;
		while (t.length() > 1 && fm.stringWidth(t + "..") > width)
		{
			t = t.substring(0, t.length() - 1);
		}
		return t.trim() + "..";
	}

	static List<String> wrap(FontMetrics fm, String text, int width)
	{
		List<String> out = new ArrayList<>();
		String line = "";
		for (String word : text.split(" "))
		{
			String tried = line.isEmpty() ? word : line + " " + word;
			if (!line.isEmpty() && fm.stringWidth(tried) > width)
			{
				out.add(line);
				line = word;
			}
			else
			{
				line = tried;
			}
		}
		out.add(line);
		return out;
	}

	static void bar(Graphics2D g, int x, int y, int w, double value)
	{
		g.setColor(TRACK);
		g.fillRect(x, y, w, BAR);
		g.setPaint(Look.lava(x, w));
		g.fill(new Rectangle2D.Double(x, y, w * Math.max(0, Math.min(1, value)), BAR));
	}

	/** One piece for each step or stop: those behind you in green, the one you're on, and the rest. */
	static void pieces(Graphics2D g, int x, int y, int w, int done, int total)
	{
		int gap = total > 20 ? 1 : 3;
		double each = (w - gap * (total - 1)) / (double) total;
		for (int i = 0; i < total; i++)
		{
			g.setColor(i < done ? Look.GOOD : i == done ? Look.FLAME : TRACK);
			g.fill(new Rectangle2D.Double(x + i * (each + gap), y, each, BAR));
		}
	}
}
