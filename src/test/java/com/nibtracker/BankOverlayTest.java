package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.util.AsyncBufferedImage;
import org.junit.Test;

/** What a run's things look like in the bank and the seed vault. */
public class BankOverlayTest
{
	private static final int SPADE = 1, LOGS = 2, SEED = 3, PENDANT = 4, USED_PENDANT = 5, LAW = 6, AIR = 7, RAKE = 8, HOPS = 9;
	/* A placeholder's own id. */
	private static final int EMPTY = 100;
	private final Map<Integer, Widget> widgets = new HashMap<>();
	private int drawn;
	private final BankOverlay overlay = new BankOverlay((Client) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{Client.class},
		(p, m, args) -> widgets.get((Integer) args[0])), null, null)
	{
		@Override
		AsyncBufferedImage sprite(int item, int many)
		{
			drawn++;
			AsyncBufferedImage i = new AsyncBufferedImage(null, 36, 32, BufferedImage.TYPE_INT_ARGB)
			{
				@Override
				public void onLoaded(Runnable r)
				{
					r.run();
				}
			};
			Graphics2D g = i.createGraphics();
			g.fillOval(8, 6, 20, 20);
			g.dispose();
			return i;
		}

		@Override
		BufferedImage edge(int item, int many, Color colour)
		{
			return new BufferedImage(36, 32, BufferedImage.TYPE_INT_ARGB);
		}

		@Override
		int real(int item)
		{
			return item % EMPTY;
		}

		@Override
		Collection<Integer> versions(int item)
		{
			return item == PENDANT ? Arrays.asList(PENDANT, USED_PENDANT) : Collections.singletonList(item);
		}
	};

	private static Widget widget(int index, int item, int many, Widget... in)
	{
		Map<String, Object> is = new HashMap<>();
		is.put("getIndex", index);
		is.put("getItemId", item);
		is.put("getItemQuantity", many);
		is.put("isHidden", false);
		is.put("isSelfHidden", false);
		is.put("getDynamicChildren", in);
		return (Widget) Proxy.newProxyInstance(BankOverlayTest.class.getClassLoader(), new Class[]{Widget.class}, (p, m, args) ->
			m.getName().equals("hashCode") ? index : m.getName().equals("equals") ? p == args[0] : is.get(m.getName()));
	}

	private void open(int list, Widget... in)
	{
		widgets.put(list, widget(-1, -1, 0, in));
	}

	private static RunBag.Row row(int item, RunBag.Kind kind, int count, RunBag.Where where, int take, int fetch, int lost)
	{
		return new RunBag.Row(item, "", kind, count, where, take, fetch, lost);
	}

	private static RunBag.Row take(int item, int count, int take)
	{
		return row(item, RunBag.Kind.BAG, count, RunBag.Where.BANK, take, 0, 0);
	}

	private String marks()
	{
		return overlay.marks.entrySet().stream().sorted(Comparator.comparing(e -> e.getKey().getIndex()))
			.map(e -> e.getKey().getIndex() + " " + (e.getValue().ticked ? "ticked" : e.getValue().text) + (e.getValue().heading == null ? "" : " (" + e.getValue().heading + ")"))
			.collect(Collectors.joining(", "));
	}

	@Test
	public void fillsWhatIsLeftToTakeASquareAtATime()
	{
		open(InterfaceID.Bankmain.ITEMS, widget(4, SPADE, 1), widget(5, LOGS, 9), widget(6, LOGS, 9), widget(7, LOGS, 9), widget(12, LOGS, 9), widget(13, SEED, 400));
		overlay.look(Arrays.asList(take(SPADE, 1, 1), take(LOGS, 4, 3), take(SEED, 30, 30)), Collections.emptyList());
		assertEquals("4 Take, 5 ticked, 6 Take, 7 Take, 12 Take, 13 Take 30", marks());
		int first = drawn;
		overlay.look(Arrays.asList(take(SPADE, 1, 1), take(LOGS, 4, 3), take(SEED, 30, 30)), Collections.emptyList());
		assertEquals("The pictures are kept.", first, drawn);
	}

	@Test
	public void tellsWhatIsWithThemInTheVaultAndNowhere()
	{
		open(InterfaceID.Bankmain.ITEMS, widget(0, EMPTY + SPADE, 0), widget(1, LOGS, Integer.MAX_VALUE), widget(2, EMPTY + SEED, 0), widget(3, HOPS, 2), widget(4, AIR, 5));
		overlay.look(Arrays.asList(row(SPADE, RunBag.Kind.BAG, 1, RunBag.Where.WITH_YOU, 0, 0, 0), row(LOGS, RunBag.Kind.BAG, 4, RunBag.Where.NOWHERE, 0, 0, 4),
			row(SEED, RunBag.Kind.BAG, 9, RunBag.Where.VAULT, 0, 9, 0), row(HOPS, RunBag.Kind.BAG, 10, RunBag.Where.NOWHERE, 0, 0, 7)), Collections.emptyList());
		assertEquals("0 ticked, 1 None, 2 Vault, 3 7 short", marks());
		open(InterfaceID.SeedVault.OBJ_LIST, widget(40, SEED, 12), widget(41, LAW, 1));
		overlay.look(Collections.singletonList(row(SEED, RunBag.Kind.BAG, 9, RunBag.Where.VAULT, 0, 9, 0)), Collections.emptyList());
		assertTrue(marks(), marks().endsWith("40 Take 9"));
		overlay.look(Collections.emptyList(), Collections.emptyList());
		assertEquals("", marks());
	}

	@Test
	public void anotherVersionIsMarkedOnlyWithoutTheVeryItem()
	{
		open(InterfaceID.Bankmain.ITEMS, widget(0, USED_PENDANT, 1), widget(1, PENDANT, 1));
		overlay.look(Collections.singletonList(take(PENDANT, 1, 1)), Collections.emptyList());
		assertEquals("1 Take", marks());
		open(InterfaceID.Bankmain.ITEMS, widget(0, USED_PENDANT, 1));
		overlay.look(Collections.singletonList(take(PENDANT, 1, 1)), Collections.emptyList());
		assertEquals("0 Take", marks());
	}

	private String spells(int index)
	{
		BankOverlay.Mark m = overlay.marks.entrySet().stream().filter(e -> e.getKey().getIndex() == index).findFirst().get().getValue();
		return m.spells.stream().map(c -> c.name + (c.ready ? " ready" : "")).collect(Collectors.joining(", ")) + (m.more > 0 ? " and " + m.more : "");
	}

	@Test
	public void headsTheRunesAndTheRemindersInTheWebsitesTabOnly()
	{
		List<RunBag.Row> rows = Arrays.asList(row(LAW, RunBag.Kind.RUNE, 5, RunBag.Where.BANK, 5, 0, 0), row(AIR, RunBag.Kind.RUNE, 15, RunBag.Where.WITH_YOU, 0, 0, 0),
			row(SEED, RunBag.Kind.LOOSE, 2, RunBag.Where.BANK, 2, 0, 0), row(RAKE, RunBag.Kind.REMINDER, 1, RunBag.Where.LEPRECHAUN, 0, 0, 0), row(HOPS, RunBag.Kind.REMINDER, 10, RunBag.Where.OPTIONAL, 0, 0, 0));
		List<RunBag.Spell> cast = Arrays.asList(new RunBag.Spell("Falador", false, true), new RunBag.Spell("House", true, false));
		open(InterfaceID.Bankmain.ITEMS, widget(36, SPADE, 1), widget(48, RAKE, 1), widget(49, HOPS, 50), widget(52, LAW, 900), widget(53, AIR, 900), widget(68, SEED, 9));
		overlay.look(rows, cast);
		assertEquals("48  (Only if you need them), 52 Take 5 (In your rune pouch), 53 ticked, 68 Take 2 (In your bag, pouch is full)", marks());
		assertEquals("Falador ready", spells(52));
		assertEquals("House", spells(68));
		open(InterfaceID.Bankmain.ITEMS, widget(3, LAW, 900), widget(90, AIR, 900), widget(7, RAKE, 1), widget(65, HOPS, 50), widget(68, SEED, 9), widget(61, SPADE, 1));
		overlay.look(rows, cast);
		assertEquals("Not in a bank of their own, nor over another item.", "3 Take 5, 68 Take 2, 90 ticked", marks());
	}

	@Test
	public void namesOnlyAsManySpellsAsThereIsRoomFor()
	{
		List<RunBag.Row> rows = Collections.singletonList(row(LAW, RunBag.Kind.RUNE, 5, RunBag.Where.BANK, 5, 0, 0));
		List<RunBag.Spell> cast = Arrays.asList("A", "B", "C", "D", "E", "F").stream().map(n -> new RunBag.Spell(n, false, false)).collect(Collectors.toList());
		open(InterfaceID.Bankmain.ITEMS, widget(52, LAW, 900));
		overlay.look(rows, cast.subList(0, 4));
		assertEquals("A, B, C, D", spells(52));
		overlay.look(rows, cast);
		assertEquals("A, B, C and 3", spells(52));
		open(InterfaceID.Bankmain.ITEMS, widget(52, LAW, 900), widget(55, SPADE, 1));
		overlay.look(rows, cast);
		assertEquals("Not over another item.", "", spells(52));
	}

	@Test
	public void drawsOverTheItemAndNotOnceItHasChanged()
	{
		Widget spade = widget(4, SPADE, 1);
		open(InterfaceID.Bankmain.ITEMS, spade);
		overlay.look(Collections.singletonList(take(SPADE, 1, 1)), Collections.emptyList());
		BufferedImage screen = new BufferedImage(60, 60, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = screen.createGraphics();
		WidgetItem at = new WidgetItem(SPADE, 1, new Rectangle(10, 10, 36, 32), spade, null);
		overlay.renderItemOverlay(g, LOGS, at);
		assertEquals(0, screen.getRGB(28, 26));
		overlay.renderItemOverlay(g, SPADE, at);
		Color in = new Color(screen.getRGB(28, 20), true);
		assertEquals(125, in.getAlpha(), 2);
		assertTrue(in.toString(), in.getRed() > 240 && in.getBlue() < 90);
		assertEquals("Only the item is filled, not its square.", 0, screen.getRGB(11, 12));
		assertNull(overlay.marks.get(widget(9, LOGS, 1)));
	}

	@Test
	public void twoKindsOfRowWithTheSameCountStayApart()
	{
		List<Widget> in = new ArrayList<>();
		for (int i = 0; i < 4; i++)
		{
			in.add(widget(i, i < 2 ? LOGS : SPADE, 3));
		}
		open(InterfaceID.Bankmain.ITEMS, in.toArray(new Widget[0]));
		overlay.look(Arrays.asList(take(LOGS, 2, 1), row(SPADE, RunBag.Kind.BAG, 2, RunBag.Where.NOWHERE, 0, 0, 1)), Collections.emptyList());
		assertEquals("0 ticked, 1 Take, 2 ticked, 3 None", marks());
	}
}
