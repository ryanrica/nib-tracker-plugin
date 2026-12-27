package com.nibtracker;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.tooltip.Tooltip;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ImageUtil;

/**
 * What the player chose to show on the game screen (▣ in the panel): goals, daily tasks, patches, the farming contract,
 * groups of patches and favourites lists. Compact is a small square each, its icon and value; Detailed is a slim line each,
 * with its name and how far along it is; Classic is its icon with a word or two beside it. A favourites list has its title over it. Hover over an entry for everything (what's
 * left, the whole run, how to get there). Size from the plugin settings; Alt-drag to move. GoalTracker works the entries out
 * once per change and set() groups them; this draws them once per change, and shows that picture every frame.
 */
@Singleton
class GoalOverlay extends Overlay
{
	/**
	 * One entry: the box it's drawn in, icon, name, value ("73/80", "3 ready"), a line of detail, progress 0..1 (-1: no
	 * bar), and hover text.
	 */
	static final class Entry
	{
		final String box;
		final BufferedImage icon;
		final String title;
		final String value;
		final String detail;
		final double progress;
		/* Something to act on now (patches ready, tasks due): the value shows in green. */
		final boolean ready;
		final String tooltip;
		/* The value for a small square: up to its first " · " ("Ready · then see Jane..." is "Ready"), in a few letters. */
		final String shortValue;
		/* What Classic says beside the icon: Due, 3 ready, 12m. */
		String words;

		Entry(String box, BufferedImage icon, String title, String value, String detail, double progress, boolean ready, String tooltip)
		{
			this.box = box == null ? "" : box;
			this.icon = icon;
			this.title = title;
			this.value = value;
			this.detail = detail == null ? "" : detail;
			this.progress = progress;
			this.ready = ready;
			this.tooltip = tooltip;
			this.shortValue = shorten(value, progress);
			this.words = words(value);
		}
	}

	/** The value up to its first " · ", without what goes without saying: "120 left" is "120", "Resets in 14h 3m" "14h 3m". */
	static String words(String value)
	{
		int dot = value.indexOf(" · ");
		return (dot > 0 ? value.substring(0, dot) : value).replaceFirst("^Resets in ", "").replaceFirst(" left$", "");
	}

	/** "120 left" is "120", "3 ready" "3", "Resets in 14h 3m" "14h", and 4,120/9,000 its percentage. */
	static String shorten(String value, double progress)
	{
		String v = words(value).replaceFirst(" (ready|due)$", "")
			.replaceFirst("^(\\d+[dh]) \\d+[hm]$", "$1");
		return v.length() > 5 && v.contains("/") && progress >= 0 ? Math.round(progress * 100) + "%" : SHORT.getOrDefault(v, v);
	}

	/** Entries drawn together, under a title when they're a favourites list. */
	@RequiredArgsConstructor
	private static final class Box
	{
		final String heading;
		final List<Entry> entries;
	}

	private static final String STAR = "★ ";
	private static final int GAP = 4;
	private static final int ROW_GAP = 2;
	private static final int ACROSS = 4;
	/* Words too long for a square. */
	private static final Map<String, String> SHORT = Map.of("Not started", "To do", "In progress", "Begun", "Topped up", "Full",
		"Diseased", "Sick", "Growing", "Grows", "Unknown", "?");

	private final Client client;
	private final TooltipManager tooltips;
	private final NibTrackerConfig config;
	private volatile List<Box> boxes = Collections.emptyList();
	/* The boxes as last drawn, drawn again when they change or an item's picture finishes loading; and where each entry is on it. */
	private final Drawn drawn = new Drawn();
	private final AtomicInteger loaded = new AtomicInteger();
	private final Map<Entry, Rectangle> places = new LinkedHashMap<>();

	@Inject
	GoalOverlay(NibTrackerPlugin plugin, Client client, TooltipManager tooltips, NibTrackerConfig config)
	{
		super(plugin);
		this.client = client;
		this.tooltips = tooltips;
		this.config = config;
		setPosition(OverlayPosition.TOP_LEFT);
	}

	/** Any thread. Groups the entries into boxes here, once per change, so render only draws. */
	void set(List<Entry> entries)
	{
		for (Entry e : entries)
		{
			if (e.icon instanceof AsyncBufferedImage)
			{
				((AsyncBufferedImage) e.icon).onLoaded(loaded::incrementAndGet);
			}
		}
		List<Box> out = new ArrayList<>();
		boolean favouriteTitles = config.overlayFavouriteTitles();
		for (Map.Entry<String, List<Entry>> b : boxes(entries))
		{
			// A favourites box can go without its "★ Farming favourites · 6 ready" title (the plugin setting).
			String title = !favouriteTitles && b.getKey().startsWith(STAR) ? null : heading(b.getKey(), b.getValue());
			Box last = out.isEmpty() ? null : out.get(out.size() - 1);
			if (title == null && last != null && last.heading == null)
			{
				last.entries.addAll(b.getValue());
			}
			else
			{
				out.add(new Box(title, new ArrayList<>(b.getValue())));
			}
		}
		this.boxes = Collections.unmodifiableList(out);
	}

	/** The entries grouped by box: boxes in the order first seen, entries in their order within each box. */
	static List<Map.Entry<String, List<Entry>>> boxes(List<Entry> entries)
	{
		Map<String, List<Entry>> byBox = new LinkedHashMap<>();
		for (Entry e : entries)
		{
			byBox.computeIfAbsent(e.box, k -> new ArrayList<>()).add(e);
		}
		List<Map.Entry<String, List<Entry>>> out = new ArrayList<>();
		for (Map.Entry<String, List<Entry>> b : byBox.entrySet())
		{
			out.add(new AbstractMap.SimpleImmutableEntry<>(b.getKey(), Collections.unmodifiableList(b.getValue())));
		}
		return out;
	}

	/** A favourites list's title: its name and how many are ready ("★ Farming favourites · 2 ready"). Null for anything else. */
	static String heading(String box, List<Entry> entries)
	{
		if (!box.startsWith(STAR))
		{
			return null;
		}
		long ready = entries.stream().filter(e -> e.ready).count();
		return ready == 0 ? box : box + " · " + ready + (box.contains("Daily tasks") ? " due" : " ready");
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		List<Box> list = boxes;
		if (list.isEmpty())
		{
			return null;
		}
		int size = config.overlaySize().px;
		NibTrackerConfig.OverlayStyle style = config.overlayStyle();
		Dimension all = drawn.show(g, on -> draw(on, list, size, style), list, size, style, loaded.get());
		Point mouse = client == null ? null : client.getMouseCanvasPosition();
		Rectangle at = getBounds();
		if (mouse != null && at != null)
		{
			places.forEach((e, area) -> hover(e, area, mouse.getX() - at.x, mouse.getY() - at.y));
		}
		return all;
	}

	private Dimension draw(Graphics2D g, List<Box> list, int size, NibTrackerConfig.OverlayStyle style)
	{
		places.clear();
		g.setFont(GameBox.font(size));
		// All in one overlay, so Alt-drag moves them together.
		int width = 0, y = 0;
		for (Box b : list)
		{
			if (b.heading != null)
			{
				Dimension d = title(g, b.heading, y);
				width = Math.max(width, d.width);
				y += d.height + ROW_GAP;
			}
			Dimension d = style == NibTrackerConfig.OverlayStyle.COMPACT ? squares(g, b.entries, size, y)
				: style == NibTrackerConfig.OverlayStyle.CLASSIC ? words(g, b.entries, size, y) : rows(g, b.entries, size, y);
			width = Math.max(width, d.width);
			y += d.height + GAP;
		}
		return new Dimension(width, y - GAP);
	}

	/** A slim line each: its icon, name and value, and how far along it is under them. */
	private Dimension rows(Graphics2D g, List<Entry> entries, int size, int y0)
	{
		FontMetrics fm = g.getFontMetrics();
		int width = GameBox.width(size), h = GameBox.row(size), icon = GameBox.rowIcon(size), x = GameBox.textX(size), y = y0;
		int room = width - x - GameBox.PAD;
		for (Entry e : entries)
		{
			GameBox.box(g, 0, y, width, h);
			drawIcon(g, e.icon, 5, y + (h - icon) / 2, icon);
			boolean bar = e.progress >= 0 && !e.ready;
			int baseline = y + (h + fm.getAscent()) / 2 - (bar ? 4 : 1);
			// A long value ("Ready · then see Jane...") gives way to its short one: hovering has the rest.
			String value = fm.stringWidth(e.value) > room / 2 ? e.shortValue : e.value;
			int w = fm.stringWidth(value);
			GameBox.text(g, GameBox.fit(fm, e.title, room - w - 6), x, baseline, Look.FG);
			GameBox.text(g, value, width - GameBox.PAD - w, baseline, valueColour(e));
			if (bar)
			{
				GameBox.bar(g, x, y + h - 9, room, e.progress);
			}
			places.put(e, new Rectangle(0, y, width, h));
			y += h + ROW_GAP;
		}
		return new Dimension(width, y - ROW_GAP - y0);
	}

	/** A small square each, a few to a row: its icon over its value. */
	private Dimension squares(Graphics2D g, List<Entry> entries, int size, int y0)
	{
		FontMetrics fm = g.getFontMetrics();
		int side = GameBox.square(size);
		for (int i = 0; i < entries.size(); i++)
		{
			Entry e = entries.get(i);
			int x = i % ACROSS * (side + GAP), y = y0 + i / ACROSS * (side + GAP);
			GameBox.box(g, x, y, side, side);
			drawIcon(g, e.icon, x + (side - size) / 2, y + 4, size);
			String value = GameBox.fit(fm, e.shortValue, side - 2);
			GameBox.text(g, value, x + (side - fm.stringWidth(value)) / 2 + 1, y + side - 4, valueColour(e));
			places.put(e, new Rectangle(x, y, side, side));
		}
		int across = Math.min(ACROSS, entries.size()), down = (entries.size() + ACROSS - 1) / ACROSS;
		return new Dimension(across * (side + GAP) - GAP, down * (side + GAP) - GAP);
	}

	/** Its icon with a word or two beside it, one under the other and all as wide as the longest, with a line for how far along it is. */
	private Dimension words(Graphics2D g, List<Entry> entries, int size, int y0)
	{
		FontMetrics fm = g.getFontMetrics();
		int h = GameBox.row(size), icon = GameBox.rowIcon(size), x = GameBox.textX(size), y = y0;
		int room = entries.stream().mapToInt(e -> fm.stringWidth(e.words)).max().orElse(0);
		for (Entry e : entries)
		{
			GameBox.box(g, 0, y, x + room + GameBox.PAD, h);
			drawIcon(g, e.icon, 5, y + (h - icon) / 2, icon);
			boolean bar = e.progress >= 0 && !e.ready;
			GameBox.text(g, e.words, x, y + (h + fm.getAscent()) / 2 - (bar ? 4 : 1), valueColour(e));
			if (bar)
			{
				GameBox.bar(g, x, y + h - 9, room, e.progress);
			}
			places.put(e, new Rectangle(0, y, x + room + GameBox.PAD, h));
			y += h + ROW_GAP;
		}
		return new Dimension(x + room + GameBox.PAD, y - ROW_GAP - y0);
	}

	private static Color valueColour(Entry e)
	{
		return e.ready ? Look.GOOD : Look.FG;
	}

	/** A favourites list's title in a box of its own. The RuneScape fonts have no ★, so it's drawn. */
	private static Dimension title(Graphics2D g, String heading, int y)
	{
		FontMetrics fm = g.getFontMetrics();
		String text = heading.substring(STAR.length());
		int star = fm.getAscent(), width = 2 * 6 + star + 3 + fm.stringWidth(text), h = star + 8;
		GameBox.box(g, 0, y, width, h);
		g.setColor(Look.ACCENT);
		g.fillPolygon(star(6, y + 4, star));
		GameBox.text(g, text, 6 + star + 3, y + 3 + star, GameBox.MUTED);
		return new Dimension(width, h);
	}

	/** A five-pointed star in an s by s square at x, y. */
	private static Polygon star(int x, int y, int s)
	{
		Polygon p = new Polygon();
		double cx = x + s / 2.0, cy = y + s / 2.0 + s * 0.05, outer = s / 2.0, inner = outer * 0.45;
		for (int i = 0; i < 10; i++)
		{
			double r = i % 2 == 0 ? outer : inner, a = -Math.PI / 2 + i * Math.PI / 5;
			p.addPoint((int) Math.round(cx + r * Math.cos(a)), (int) Math.round(cy + r * Math.sin(a)));
		}
		return p;
	}

	private void drawIcon(Graphics2D g, BufferedImage img, int x, int y, int box)
	{
		if (img == null || img.getWidth() <= 0)
		{
			return;
		}
		double s = Math.min((double) box / img.getWidth(), (double) box / img.getHeight());
		int w = Math.max(1, (int) Math.round(img.getWidth() * s)), h = Math.max(1, (int) Math.round(img.getHeight() * s));
		// Resized smoothly: stretching it as it's drawn blurs the pixel art.
		BufferedImage fit = w == img.getWidth() && h == img.getHeight() ? img : ImageUtil.resizeImage(img, w, h);
		g.drawImage(fit, x + (box - w) / 2, y + (box - h) / 2, null);
	}

	private void hover(Entry e, Rectangle area, int x, int y)
	{
		if (e.tooltip != null && !e.tooltip.isEmpty() && area.contains(x, y))
		{
			tooltips.add(new Tooltip(e.tooltip));
		}
	}
}
