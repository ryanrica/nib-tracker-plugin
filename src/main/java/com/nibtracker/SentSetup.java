package com.nibtracker;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.ItemContainer;
import net.runelite.api.ScriptID;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemVariationMapping;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.banktags.BankTagsPlugin;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.TagManager;
import net.runelite.client.plugins.banktags.tabs.Layout;
import net.runelite.client.plugins.banktags.tabs.LayoutManager;

/**
 * A gear setup the player sent from the website, laid out in their bank as a tag tab through RuneLite's own Bank Tags
 * plugin. It only changes what the bank shows, under one tag of this plugin's own, and never touches the player's tags or
 * items. Client thread only.
 */
@Singleton
class SentSetup
{
	/* The bank's title while it's open. No tag a player has starts with it. */
	static final String TAG = "sent from nib tracker";

	private final Client client;
	private final ItemManager itemManager;
	private final BankTagsService bankTags;
	private final TagManager tagManager;
	private final LayoutManager layoutManager;
	private final PluginManager pluginManager;

	private Map<Integer, Integer> cells = Collections.emptyMap();
	/* Waiting for the bank to open. */
	private boolean pending;
	/* The bank closed with this tab open, so Bank Tags would open it again next time. */
	private boolean leftOpen;

	@Inject
	SentSetup(Client client, ItemManager itemManager, BankTagsService bankTags, TagManager tagManager, LayoutManager layoutManager, PluginManager pluginManager)
	{
		this.client = client;
		this.itemManager = itemManager;
		this.bankTags = bankTags;
		this.tagManager = tagManager;
		this.layoutManager = layoutManager;
		this.pluginManager = pluginManager;
	}

	/** Holds a setup in place of the last one and shows it when the bank is open. False when Bank Tags is off. */
	boolean show(String name, Map<Integer, Integer> cells)
	{
		this.cells = cells;
		open();
		return bankTagsOn();
	}

	void open()
	{
		pending = !cells.isEmpty();
		if (bankOpen())
		{
			bankOpened();
		}
	}

	void clear()
	{
		if (cells.isEmpty())
		{
			return;
		}
		cells = Collections.emptyMap();
		pending = false;
		if (TAG.equals(bankTags.getActiveTag()) || leftOpen && !bankOpen())
		{
			bankTags.closeBankTag();
		}
		leftOpen = false;
		unsave();
	}

	/* After Bank Tags has set up its tabs, as Inventory Setups does it. */
	@Subscribe(priority = -1)
	public void onScriptPreFired(ScriptPreFired e)
	{
		if (e.getScriptId() == ScriptID.BANKMAIN_INIT)
		{
			bankOpened();
		}
	}

	/* Before Bank Tags forgets which tab is open. */
	@Subscribe(priority = 1)
	public void onWidgetClosed(WidgetClosed e)
	{
		if (e.getGroupId() == InterfaceID.BANKMAIN && e.isUnload())
		{
			bankClosing();
		}
	}

	void bankOpened()
	{
		leftOpen = false;
		if (cells.isEmpty())
		{
			// Bank Tags remembers the last tab between sessions, but this one is gone.
			if (TAG.equals(bankTags.getActiveTag()))
			{
				bankTags.closeBankTag();
				unsave();
			}
			return;
		}
		if (!pending || !bankTagsOn())
		{
			return;
		}
		pending = false;
		Layout layout = new Layout(TAG);
		cells.forEach((cell, item) -> layout.setItemAtPos(item, cell));
		save(layout);
		bankTags.openBankTag(TAG, 0);
	}

	void bankClosing()
	{
		leftOpen = TAG.equals(bankTags.getActiveTag());
	}

	/** Whether a bank item belongs in the setup: an item sent, or another version of one (doses, charges) that isn't banked. */
	static boolean tagged(int id, Collection<Integer> wanted, IntUnaryOperator base, IntPredicate banked)
	{
		return wanted.contains(id)
			|| wanted.stream().anyMatch(w -> base.applyAsInt(w) == base.applyAsInt(id) && !banked.test(w));
	}

	private boolean contains(int itemId)
	{
		ItemContainer bank = client.getItemContainer(InventoryID.BANK);
		return tagged(itemManager.canonicalize(itemId), cells.values(), ItemVariationMapping::map, id -> bank != null && bank.contains(id));
	}

	void save(Layout layout)
	{
		tagManager.registerTag(TAG, this::contains);
		layoutManager.saveLayout(layout);
	}

	void unsave()
	{
		tagManager.unregisterTag(TAG);
		layoutManager.removeLayout(TAG);
	}

	boolean bankOpen()
	{
		return client.getWidget(InterfaceID.Bankmain.UNIVERSE) != null;
	}

	boolean bankTagsOn()
	{
		return pluginManager.getPlugins().stream().anyMatch(p -> p instanceof BankTagsPlugin && pluginManager.isPluginEnabled(p));
	}
}
