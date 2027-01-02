package com.nibtracker;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.WidgetItemOverlay;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ImageUtil;

/**
 * A farm run's things in the bank and the seed vault. What's still to take is filled in gold with how many; what the player has
 * with them is ticked; what they don't own is red. Headings say which ones go in the rune pouch and which are only reminders.
 * It only draws. What to draw is worked out once a tick.
 */
@Singleton
class BankOverlay extends WidgetItemOverlay
{
	private static final Color TAKE = RouteClickOverlay.GOLD, NONE = Look.BAD;
	/* How strongly an item is filled, of 255: enough to stand out, and still see what it is. */
	private static final int FILL = 125;
	private static final Stroke TICK = new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND), TICK_EDGE = new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	/* The website's tab has the reminders under the gear and the runes under the bag, each in a block three squares wide. */
	private static final int ROW = 8, BLOCK = 3, UNDER_BAG = 4;
	private static final String IN_POUCH = "In your rune pouch", IN_BAG = "In your bag, pouch is full", IF_NEEDED = "Only if you need them", TELEPORTS = "Teleports", SPELLS = "Spells";
	/* What the website sends beside the teleports: what the run casts on its patches. */
	private static final List<String> ON_PATCHES = Arrays.asList("Fertile Soil", "Resurrect");
	/* Between one bank square and the next. */
	private static final int ACROSS = 48;
	/* A heading's height over its squares. The names beside the runes start in the gap before the last column, so the longest and its tick end before the bank's scroll bar. */
	private static final int OVER = 6, NAMES = BLOCK * ACROSS - 6, LINE = 12, BESIDE = 3;
	/* The most that "Take" still fits beside in a square's width. */
	private static final int TAKES = 999;

	/** What's drawn over one square. */
	@RequiredArgsConstructor
	static final class Mark
	{
		/* What the square held when it was looked at: the bank may have moved on since. */
		final int item;
		final String text;
		final BufferedImage picture;
		final boolean ticked;
		/* A heading for the block of squares that this one starts, how far left of this one the block is, and the spells its runes are for. */
		String heading;
		int left;
		List<RunBag.Spell> spells = Collections.emptyList();
		int more;
	}

	private final Client client;
	private final ItemManager itemManager;
	private final ItemVersions versions;
	private List<RunBag.Row> rows = Collections.emptyList();
	/* Every version that does for each thing to bring. */
	private final Map<Integer, RunBag.Row> byItem = new HashMap<>();
	private final Map<String, BufferedImage> pictures = new HashMap<>();
	/* The bank's squares that hold something. */
	private final Set<Integer> filled = new HashSet<>();
	private List<RunBag.Spell> spells = Collections.emptyList();
	private String casts;
	/* How wide the longest spell's name is; 0 until it has been measured. */
	private int longest;
	Map<Widget, Mark> marks = Collections.emptyMap();

	@Inject
	BankOverlay(Client client, ItemManager itemManager, ItemVersions versions)
	{
		this.client = client;
		this.itemManager = itemManager;
		this.versions = versions;
		showOnBank();
		showOnInterfaces(InterfaceID.SEED_VAULT);
	}

	/** Finds what to mark until the next tick. Client thread. */
	void look(List<RunBag.Row> bring, List<RunBag.Spell> cast)
	{
		if (!cast.equals(spells))
		{
			spells = cast;
			casts = cast.stream().anyMatch(c -> ON_PATCHES.contains(c.name)) ? SPELLS : TELEPORTS;
			longest = 0;
		}
		if (!bring.equals(rows))
		{
			rows = bring;
			byItem.clear();
			pictures.clear();
			bring.forEach(r -> versions(r.item).forEach(v -> byItem.putIfAbsent(v, r)));
			bring.forEach(r -> byItem.put(r.item, r));
		}
		if (bring.isEmpty())
		{
			marks = Collections.emptyMap();
			return;
		}
		Map<Widget, Mark> out = new HashMap<>();
		Map<RunBag.Row, List<Widget>> bank = squares(InterfaceID.Bankmain.ITEMS);
		bank.forEach((r, at) -> mark(out, r, at));
		Map<Boolean, List<RunBag.Spell>> by = spells.stream().collect(Collectors.partitioningBy(c -> c.loose));
		heading(out, bank, RunBag.Kind.RUNE, IN_POUCH, UNDER_BAG, by.get(false));
		heading(out, bank, RunBag.Kind.LOOSE, IN_BAG, UNDER_BAG, by.get(true));
		heading(out, bank, RunBag.Kind.REMINDER, IF_NEEDED, 0, Collections.emptyList());
		squares(InterfaceID.SeedVault.OBJ_LIST).forEach((r, at) -> {
			if (r.fetch > 0)
			{
				out.put(at.get(0), take(at.get(0), r.fetch));
			}
		});
		marks = out;
	}

	/* Where each thing is: the very item, and only without it the first other version. */
	private Map<RunBag.Row, List<Widget>> squares(int list)
	{
		Widget in = client.getWidget(list);
		Widget[] all = in == null || in.isHidden() ? null : in.getDynamicChildren();
		Map<RunBag.Row, List<Widget>> out = new LinkedHashMap<>();
		if (list == InterfaceID.Bankmain.ITEMS)
		{
			filled.clear();
		}
		for (Widget w : all == null ? new Widget[0] : all)
		{
			int item = w == null || w.getItemId() <= 0 || w.isSelfHidden() ? 0 : real(w.getItemId());
			RunBag.Row r = byItem.get(item);
			if (item > 0 && list == InterfaceID.Bankmain.ITEMS)
			{
				filled.add(w.getIndex());
			}
			if (r != null)
			{
				List<Widget> at = out.computeIfAbsent(r, x -> new ArrayList<>());
				boolean first = at.isEmpty() || real(at.get(0).getItemId()) == item, better = !first && item == r.item;
				if (better)
				{
					at.clear();
				}
				if (first || better)
				{
					at.add(w);
				}
			}
		}
		return out;
	}

	private void mark(Map<Widget, Mark> out, RunBag.Row r, List<Widget> at)
	{
		if (r.kind == RunBag.Kind.REMINDER)
		{
			return;
		}
		if (at.size() > 1 && at.size() == r.count)
		{
			// A square each, as in the bag.
			int have = r.count - r.take - r.fetch - r.lost;
			for (int i = 0; i < at.size(); i++)
			{
				Widget w = at.get(i);
				RunBag.Where where = i >= have + r.take + r.fetch ? RunBag.Where.NOWHERE : i >= have + r.take ? RunBag.Where.VAULT : i >= have ? RunBag.Where.BANK : r.where == RunBag.Where.LEPRECHAUN ? r.where : RunBag.Where.WITH_YOU;
				put(out, w, where, 1, "None");
			}
			return;
		}
		put(out, at.get(0), r.where, r.take, r.lost < r.count ? r.lost + " short" : "None");
	}

	private void put(Map<Widget, Mark> out, Widget w, RunBag.Where where, int take, String none)
	{
		switch (where)
		{
			case WITH_YOU:
				out.put(w, new Mark(w.getItemId(), "", null, true));
				break;
			case BANK:
				out.put(w, take(w, take));
				break;
			case VAULT:
			case MAYBE_VAULT:
				out.put(w, new Mark(w.getItemId(), "Vault", null, false));
				break;
			case NOWHERE:
				out.put(w, new Mark(w.getItemId(), none, filled(w, NONE), false));
				break;
			default:
				break;
		}
	}

	private Mark take(Widget w, int n)
	{
		return new Mark(w.getItemId(), n > TAKES ? String.valueOf(n) : n > 1 ? "Take " + n : "Take", filled(w, TAKE), false);
	}

	/*
	 * Over a block of the website's own tab, three squares to a row from {@code column} on with a free row above for its name.
	 * {@code named} are the spells its runes are for, in the free squares beside it.
	 */
	private void heading(Map<Widget, Mark> out, Map<RunBag.Row, List<Widget>> bank, RunBag.Kind kind, String text, int column, List<RunBag.Spell> named)
	{
		List<Widget> at = rows.stream().filter(r -> r.kind == kind).map(r -> bank.containsKey(r) ? bank.get(r).get(0) : null).collect(Collectors.toList());
		if (at.isEmpty() || at.contains(null))
		{
			return;
		}
		Widget first = Collections.min(at, Comparator.comparing(Widget::getIndex));
		int top = first.getIndex() / ROW, in = first.getIndex() % ROW - column, lines = (at.size() + in + BLOCK - 1) / BLOCK;
		if (at.stream().anyMatch(w -> w.getIndex() % ROW < column || w.getIndex() % ROW >= column + BLOCK || w.getIndex() / ROW >= top + lines)
			|| IntStream.range(0, BLOCK).anyMatch(i -> filled.contains((top - 1) * ROW + column + i)))
		{
			return;
		}
		Mark m = out.computeIfAbsent(first, w -> new Mark(w.getItemId(), "", null, false));
		m.heading = text;
		m.left = -in * ACROSS;
		if (IntStream.range(0, lines).noneMatch(i -> filled.contains((top + i) * ROW + column + BLOCK)))
		{
			int room = lines * BESIDE + 1, more = named.size() - room;
			m.spells = more <= 0 ? named : named.subList(0, room - 1);
			m.more = more <= 0 ? 0 : more + 1;
		}
	}

	/* The item's own shape in a colour, with its edge. */
	private BufferedImage filled(Widget w, Color colour)
	{
		int n = w.getItemQuantity(), many = n <= 0 || n == Integer.MAX_VALUE ? 1 : n;
		return pictures.computeIfAbsent(real(w.getItemId()) + " " + many + " " + colour.getRGB(), k -> {
			AsyncBufferedImage item = sprite(real(w.getItemId()), many);
			BufferedImage out = new BufferedImage(item.getWidth(), item.getHeight(), BufferedImage.TYPE_INT_ARGB);
			item.onLoaded(() -> {
				Graphics2D g = out.createGraphics();
				g.drawImage(ImageUtil.fillImage(item, new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), FILL)), 0, 0, null);
				g.drawImage(edge(real(w.getItemId()), many, colour), 0, 0, null);
				g.dispose();
			});
			return out;
		});
	}

	AsyncBufferedImage sprite(int item, int many)
	{
		return itemManager.getImage(item, many, false);
	}

	BufferedImage edge(int item, int many, Color colour)
	{
		return itemManager.getItemOutline(item, many, colour);
	}

	/* The item itself for a placeholder. */
	int real(int item)
	{
		return itemManager.canonicalize(item);
	}

	Collection<Integer> versions(int item)
	{
		return versions.of(item);
	}

	@Override
	public void renderItemOverlay(Graphics2D g, int itemId, WidgetItem at)
	{
		Mark m = marks.get(at.getWidget());
		if (m == null || m.item != itemId)
		{
			return;
		}
		Rectangle r = at.getCanvasBounds();
		if (m.picture != null)
		{
			g.drawImage(m.picture, r.x, r.y, null);
		}
		if (m.ticked)
		{
			tick(g, r.x + r.width - 14, r.y + r.height - 8, 4, 7);
		}
		g.setFont(FontManager.getRunescapeSmallFont());
		if (!m.text.isEmpty())
		{
			FontMetrics f = g.getFontMetrics();
			say(g, m.text, r.x + (r.width - f.stringWidth(m.text)) / 2, r.y + r.height);
		}
		if (m.heading != null)
		{
			block(g, m, r, at.getWidget().getParent());
		}
	}

	/* A block's name over it and its spells beside it, kept inside the list as it scrolls. */
	private void block(Graphics2D g, Mark m, Rectangle r, Widget list)
	{
		Shape was = g.getClip();
		if (list != null)
		{
			g.clip(list.getBounds());
		}
		int x = r.x + m.left, beside = x + NAMES, lines = m.spells.size() + (m.more > 0 ? 1 : 0);
		say(g, m.heading, x, r.y - OVER);
		if (lines > 0)
		{
			if (longest == 0)
			{
				longest = spells.stream().mapToInt(c -> g.getFontMetrics().stringWidth(c.name)).max().orElse(0);
			}
			say(g, casts, beside, r.y - OVER);
			int y = r.y + LINE + Math.max(0, BESIDE - lines) * LINE / 2;
			for (RunBag.Spell c : m.spells)
			{
				say(g, c.name, beside, y);
				if (c.ready)
				{
					tick(g, beside + longest + 4, y - 5, 3, 5);
				}
				y += LINE;
			}
			if (m.more > 0)
			{
				say(g, "and " + m.more + " more", beside, y);
			}
		}
		g.setClip(was);
	}

	private static void say(Graphics2D g, String text, int x, int y)
	{
		g.setColor(Color.BLACK);
		g.drawString(text, x + 1, y + 1);
		g.drawString(text, x + 1, y);
		g.drawString(text, x - 1, y);
		g.drawString(text, x, y - 1);
		g.setColor(Look.FG);
		g.drawString(text, x, y);
	}

	/* Down by one length and up by the other, from its left end. */
	private static void tick(Graphics2D g, int x, int y, int down, int up)
	{
		Object was = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
		Stroke line = g.getStroke();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		int[] across = {x, x + down, x + down + up}, along = {y, y + down, y + down - up - down / 2};
		g.setStroke(TICK_EDGE);
		g.setColor(Color.BLACK);
		g.drawPolyline(across, along, across.length);
		g.setStroke(TICK);
		g.setColor(Look.GOOD);
		g.drawPolyline(across, along, across.length);
		g.setStroke(line);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, was);
	}
}
