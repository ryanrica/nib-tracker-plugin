package com.nibtracker;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.LinearGradientPaint;
import java.awt.Paint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;
import net.runelite.client.ui.FontManager;

/** Nib Tracker's look, Lava on RuneLite's own grey: the colours, the font, and what the panel and the game screen's boxes draw with them. */
final class Look
{
	/* One accent for what's switched on or can be pressed, green only for ready or done, red only for a patch that needs you. */
	static final Color ACCENT = new Color(0xFF7A1F);
	static final Color HOT = new Color(0xFF4F2B);
	static final Color FLAME = new Color(0xFFC24D);
	static final Color GOOD = new Color(0x46E08A);
	static final Color BAD = new Color(0xFF5A76);
	static final Color FG = Color.WHITE;
	static final Color FG_2 = new Color(0xE4E2E0);
	static final Color MUTED = new Color(0xB9B6B4);
	static final Color TILE = new Color(0x1E1E1E);
	static final Color TILE_HI = new Color(0x282828);
	static final Color LINE = new Color(0x3B3B3B);
	static final Color LINE_HI = new Color(0x8A8A8A);
	static final Color WELL = new Color(0x121212);
	static final Color WASH = new Color(0x47301F);
	static final Color ON_ACCENT = new Color(0x1A0B02);
	static final Color LEFT = new Color(0x434343);
	private static final Color GLOW = new Color(255, 122, 31, 96);
	private static final Color GLOW_OUT = new Color(255, 122, 31, 0);
	private static final float[] BAR_STOPS = {0, .6f, 1};
	private static final Color[] BAR_COLOURS = {HOT, ACCENT, FLAME};

	/* Inter, Nib Tracker's own face (OFL, bundled), for the panel. The game screen keeps the game's font. */
	private static final Font REGULAR = font("Inter-Regular.ttf");
	private static final Font SEMIBOLD = font("Inter-SemiBold.ttf");
	static final Font FIGURE = SEMIBOLD.deriveFont(17f);
	static final Font HEAD = SEMIBOLD.deriveFont(15f);
	static final Font TITLE = SEMIBOLD.deriveFont(13f);
	static final Font VALUE = SEMIBOLD.deriveFont(12f);
	static final Font BUTTON = SEMIBOLD.deriveFont(11.5f);
	static final Font BODY = REGULAR.deriveFont(12f);
	static final Font SMALL = REGULAR.deriveFont(11f);

	static final int RADIUS = 8;
	static final int BUTTON_RADIUS = 7;
	static final FontRenderContext FRC = new FontRenderContext(null, true, true);

	enum Mark
	{
		NEXT, BACK, OPEN, DONE, SITE, SYNC, PLAY, ADD
	}

	private Look()
	{
	}

	private static Font font(String file)
	{
		try (InputStream in = Look.class.getResourceAsStream("fonts/" + file))
		{
			return in == null ? FontManager.getRunescapeSmallFont() : Font.createFont(Font.TRUETYPE_FONT, in);
		}
		catch (FontFormatException | IOException e)
		{
			return FontManager.getRunescapeSmallFont();
		}
	}

	static void smooth(Graphics2D g)
	{
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
	}

	static double width(Font font, String text)
	{
		return font.getStringBounds(text, FRC).getWidth();
	}

	static void text(Graphics2D g, Font font, Color colour, String text, double x, double baseline)
	{
		g.setFont(font);
		g.setColor(colour);
		g.drawString(text, (float) x, (float) baseline);
	}

	/** Cut to fit a width, ending "…" when it's cut. */
	static String cut(Font font, String text, double width)
	{
		return cut(t -> width(font, t), text, width, "…");
	}

	static String cut(ToDoubleFunction<String> measure, String text, double width, String end)
	{
		if (measure.applyAsDouble(text) <= width)
		{
			return text;
		}
		String t = text;
		while (t.length() > 1 && measure.applyAsDouble(t + end) > width)
		{
			t = t.substring(0, t.length() - 1);
		}
		return t.trim() + end;
	}

	/** Words onto lines, a word longer than a line broken; past {@code max} lines (0: no limit) the last ends "…". */
	static List<String> wrap(Font font, String text, double width, int max)
	{
		List<String> out = wrap(t -> width(font, t), text, width);
		if (max == 0 || out.size() <= max)
		{
			return out;
		}
		String rest = String.join(" ", out.subList(max - 1, out.size()));
		out.subList(max - 1, out.size()).clear();
		out.add(cut(font, rest, width));
		return out;
	}

	static List<String> wrap(ToDoubleFunction<String> measure, String text, double width)
	{
		List<String> out = new ArrayList<>();
		String line = "";
		for (String word : text.split(" "))
		{
			String tried = line.isEmpty() ? word : line + " " + word;
			if (measure.applyAsDouble(tried) <= width)
			{
				line = tried;
				continue;
			}
			if (!line.isEmpty())
			{
				out.add(line);
			}
			line = word;
			while (measure.applyAsDouble(line) > width && line.length() > 1)
			{
				int n = line.length() - 1;
				while (n > 1 && measure.applyAsDouble(line.substring(0, n)) > width)
				{
					n--;
				}
				out.add(line.substring(0, n));
				line = line.substring(n);
			}
		}
		if (!line.isEmpty())
		{
			out.add(line);
		}
		return out;
	}

	/** A rounded box: its fill and its outline, either of which can be null. */
	static void box(Graphics2D g, double x, double y, double w, double h, double radius, Color fill, Color outline)
	{
		if (fill != null)
		{
			g.setColor(fill);
			g.fill(new RoundRectangle2D.Double(x, y, w, h, radius * 2, radius * 2));
		}
		if (outline != null)
		{
			g.setColor(outline);
			g.setStroke(new BasicStroke(1));
			g.draw(new RoundRectangle2D.Double(x + .5, y + .5, w - 1, h - 1, radius * 2 - 1, radius * 2 - 1));
		}
	}

	/** The bright card: a whole outline in the accent and a warm corner behind its picture. There's one on a page at most. */
	static void bright(Graphics2D g, int w, int h)
	{
		box(g, 0, 0, w, h, RADIUS, TILE_HI, null);
		g.setPaint(new RadialGradientPaint(30, 28, 150, new float[]{0, 1}, new Color[]{GLOW, GLOW_OUT}));
		g.fill(new RoundRectangle2D.Double(0, 0, w, h, RADIUS * 2, RADIUS * 2));
		box(g, 0, 0, w, h, RADIUS, null, ACCENT);
	}

	static void mainButton(Graphics2D g, int w, int h, boolean hovered)
	{
		g.setPaint(new GradientPaint(0, 0, hovered ? FLAME.brighter() : FLAME, 0, h * 1.6f, ACCENT));
		g.fill(new RoundRectangle2D.Double(0, 0, w, h, 12, 12));
	}

	/** Lava across {@code w}, for a bar drawn from {@code x}. */
	static Paint lava(double x, double w)
	{
		return new LinearGradientPaint((float) x, 0, (float) (x + Math.max(1, w)), 0, BAR_STOPS, BAR_COLOURS);
	}

	/** How far along something is; {@code fixed} is one colour for the fill, or null for the usual. */
	static void bar(Graphics2D g, double x, double y, double w, double h, double value, Color fixed)
	{
		box(g, x, y, w, h, h / 2, WELL, null);
		if (value > 0)
		{
			g.setPaint(fixed == null ? lava(x, w) : fixed);
			g.fill(new RoundRectangle2D.Double(x, y, Math.max(h, w * Math.min(1, value)), h, h, h));
		}
	}

	/** One piece a step or a stop: the ones behind you, the one you're on, and the rest in {@code left}. */
	static void pieces(Graphics2D g, double x, double y, double w, double h, double arc, Color left, RouteProgress at)
	{
		double gap = at.total > 20 ? 1 : 3, each = (w - gap * (at.total - 1)) / at.total;
		for (int i = 0; i < at.total; i++)
		{
			g.setColor(i < at.done ? GOOD : i == at.done ? FLAME : left);
			double from = x + i * (each + gap);
			g.fill(arc == 0 ? new Rectangle2D.Double(from, y, each, h) : new RoundRectangle2D.Double(from, y, each, h, arc, arc));
		}
	}

	/** An image scaled to fit a square, in the middle of it. */
	static void image(Graphics2D g, Image image, double x, double y, double box, float alpha)
	{
		if (image == null || image.getWidth(null) <= 0)
		{
			return;
		}
		int iw = image.getWidth(null), ih = image.getHeight(null);
		double z = Math.min(box / iw, box / ih);
		AffineTransform at = AffineTransform.getTranslateInstance(x + (box - iw * z) / 2, y + (box - ih * z) / 2);
		at.scale(z, z);
		Composite before = g.getComposite();
		if (alpha < 1)
		{
			g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
		}
		g.drawImage(image, at, null);
		g.setComposite(before);
	}

	/** A small drawn mark in a 12px box. */
	static void mark(Graphics2D g, Mark mark, double x, double y, Color colour)
	{
		g.setColor(colour);
		g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		Path2D p = new Path2D.Double();
		switch (mark)
		{
			case NEXT:
				g.draw(path(p, x, y, 4.5, 2.5, 8, 6, 4.5, 9.5));
				break;
			case BACK:
				g.draw(path(p, x, y, 7.5, 2.5, 4, 6, 7.5, 9.5));
				break;
			case OPEN:
				g.draw(path(p, x, y, 2.5, 4.5, 6, 8, 9.5, 4.5));
				break;
			case DONE:
				g.draw(path(p, x, y, 2, 6.5, 4.8, 9.2, 10, 3));
				break;
			case SITE:
				g.draw(path(p, x, y, 5, 2.5, 2, 2.5, 2, 10, 9.5, 10, 9.5, 7));
				g.draw(new Line2D.Double(x + 6, y + 6, x + 10.3, y + 1.7));
				g.draw(path(new Path2D.Double(), x, y, 7.3, 1.5, 10.5, 1.5, 10.5, 4.7));
				break;
			case SYNC:
				g.draw(new Arc2D.Double(x + 1.8, y + 1.8, 8.4, 8.4, 60, 270, Arc2D.OPEN));
				g.draw(path(p, x, y, 6.5, .2, 9.2, 2.2, 6.6, 4.4));
				break;
			case PLAY:
				g.fill(path(p, x, y, 2.5, 1, 10.5, 6, 2.5, 11));
				break;
			case ADD:
				g.draw(new Line2D.Double(x + 1.5, y + 6, x + 10.5, y + 6));
				g.draw(new Line2D.Double(x + 6, y + 1.5, x + 6, y + 10.5));
				break;
		}
	}

	private static Path2D path(Path2D p, double x, double y, double... at)
	{
		p.moveTo(x + at[0], y + at[1]);
		for (int i = 2; i < at.length; i += 2)
		{
			p.lineTo(x + at[i], y + at[i + 1]);
		}
		return p;
	}

	/** The tick on a green dot, 12px. */
	static void tickDot(Graphics2D g, double x, double y)
	{
		g.setColor(GOOD);
		g.fill(new Ellipse2D.Double(x, y, 12, 12));
		mark(g, Mark.DONE, x, y, Color.BLACK);
	}
}
