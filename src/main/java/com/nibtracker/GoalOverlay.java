package com.nibtracker;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.inject.Singleton;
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
 * groups of patches and favourites lists, all in one run with what belongs together side by side. Compact is a small square each, its icon and value; Detailed is a slim line each,
 * with its name and how far along it is; Classic is its icon with a word or two beside it. Hover over an entry for everything (what's
 * left, the whole run, how to get there). Size from the plugin settings; Alt-drag to move. GoalTracker works the entries out
 * once per change and set() groups them; this draws them once per change, and shows that picture every frame.
 */
@Singleton
class GoalOverlay extends Overlay
{
	/**
	 * One entry: what it belongs with, icon, name, value ("73/80", "3 ready"), a line of detail, progress 0..1 (-1: no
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
		/* A farm patch or run that's only waiting to grow: off the screen unless the player wants timers there. */
		boolean waiting;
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

	private static final int GAP = 4;
	private static final int ROW_GAP = 2;
	private static final int ACROSS = 4;
	/* Words too long for a square. */
	private static final Map<String, String> SHORT = Map.of("Not started", "To do", "In progress", "Begun", "Topped up", "Full",
		"Diseased", "Sick", "Growing", "Grows", FarmRows.UNSEEN, "?");

	private final Client client;
	private final TooltipManager tooltips;
	private final NibTrackerConfig config;
	private volatile List<Entry> entries = Collections.emptyList();
	/* The entries as last drawn, drawn again when they change or an item's picture finishes loading; and where each entry is on it. */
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

	/** Any thread. Puts the entries in order here, once per change, so render only draws. */
	void set(List<Entry> entries)
	{
		for (Entry e : entries)
		{
			if (e.icon instanceof AsyncBufferedImage)
			{
				((AsyncBufferedImage) e.icon).onLoaded(loaded::incrementAndGet);
			}
		}
		this.entries = together(entries);
	}

	/** The entries of a box side by side: boxes in the order first seen, entries in their order within each. */
	static List<Entry> together(List<Entry> entries)
	{
		Map<String, List<Entry>> byBox = new LinkedHashMap<>();
		entries.forEach(e -> byBox.computeIfAbsent(e.box, k -> new ArrayList<>()).add(e));
		return byBox.values().stream().flatMap(List::stream).collect(Collectors.toList());
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		List<Entry> list = entries;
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

	private Dimension draw(Graphics2D g, List<Entry> list, int size, NibTrackerConfig.OverlayStyle style)
	{
		places.clear();
		g.setFont(GameBox.font(size));
		return style == NibTrackerConfig.OverlayStyle.COMPACT ? squares(g, list, size)
			: style == NibTrackerConfig.OverlayStyle.CLASSIC ? words(g, list, size) : rows(g, list, size);
	}

	/** A slim line each: its icon, name and value, and how far along it is under them. */
	private Dimension rows(Graphics2D g, List<Entry> entries, int size)
	{
		FontMetrics fm = g.getFontMetrics();
		int width = GameBox.width(size), h = GameBox.row(size), icon = GameBox.rowIcon(size), x = GameBox.textX(size), y = 0;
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
		return new Dimension(width, y - ROW_GAP);
	}

	/** A small square each, a few to a row: its icon over its value. */
	private Dimension squares(Graphics2D g, List<Entry> entries, int size)
	{
		FontMetrics fm = g.getFontMetrics();
		int side = GameBox.square(size);
		for (int i = 0; i < entries.size(); i++)
		{
			Entry e = entries.get(i);
			int x = i % ACROSS * (side + GAP), y = i / ACROSS * (side + GAP);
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
	private Dimension words(Graphics2D g, List<Entry> entries, int size)
	{
		FontMetrics fm = g.getFontMetrics();
		int h = GameBox.row(size), icon = GameBox.rowIcon(size), x = GameBox.textX(size), y = 0;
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
		return new Dimension(x + room + GameBox.PAD, y - ROW_GAP);
	}

	private static Color valueColour(Entry e)
	{
		return e.ready ? Look.GOOD : Look.FG;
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
