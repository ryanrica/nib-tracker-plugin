package com.nibtracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.ItemContainer;
import net.runelite.api.ScriptID;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemVariationMapping;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.banktags.BankTagsPlugin;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.TagManager;
import net.runelite.client.plugins.banktags.tabs.Layout;
import net.runelite.client.plugins.banktags.tabs.LayoutManager;
import net.runelite.client.util.Text;

/**
 * A gear setup the player sent from the website, kept as a tag tab in their bank by RuneLite's own Bank Tags plugin: the
 * same tags, layout and tab its own Import tag tab makes. It only writes to tabs named as below, never to the player's
 * other tabs or items. Client thread only.
 */
@Singleton
class SentSetup
{
	/* The one tab each setup replaces, or the start of each setup's own. */
	static final String ONE = "nib tracker";
	static final String EACH = "nib ";
	/* Where the website puts the weapon: the third row's first cell. */
	private static final int WEAPON_CELL = 16;

	private final Client client;
	private final ItemManager itemManager;
	private final BankTagsService bankTags;
	private final TagManager tagManager;
	private final LayoutManager layoutManager;
	private final PluginManager pluginManager;
	private final ConfigManager configManager;
	private final NibTrackerConfig config;

	/* The last setup's tab, or null. */
	private String tag;
	/* Waiting for the bank to open. */
	private boolean pending;
	/* Tabs made with the bank open: Bank Tags saves its own copy of the list until the bank closes, so they join it then. */
	private final Set<String> unlisted = new LinkedHashSet<>();
	private final Set<String> registered = new LinkedHashSet<>();

	@Inject
	SentSetup(Client client, ItemManager itemManager, BankTagsService bankTags, TagManager tagManager, LayoutManager layoutManager,
		PluginManager pluginManager, ConfigManager configManager, NibTrackerConfig config)
	{
		this.client = client;
		this.itemManager = itemManager;
		this.bankTags = bankTags;
		this.tagManager = tagManager;
		this.layoutManager = layoutManager;
		this.pluginManager = pluginManager;
		this.configManager = configManager;
		this.config = config;
	}

	/** Looks after the tabs from other days too. */
	void start()
	{
		tabs().stream().filter(t -> t.equals(ONE) || t.startsWith(EACH)).forEach(this::register);
	}

	void stop()
	{
		bankClosed();
		registered.forEach(this::unregister);
		registered.clear();
	}

	/** Saves a setup as a tab and opens it with the bank. False when Bank Tags is off. */
	boolean show(String name, Map<Integer, Integer> cells)
	{
		tag = config.sentTabs() == NibTrackerConfig.SentTabs.EACH ? tabName(name) : ONE;
		Layout layout = new Layout(tag);
		cells.forEach((cell, item) -> layout.setItemAtPos(item, cell));
		save(layout, cells.getOrDefault(WEAPON_CELL, cells.values().iterator().next()));
		register(tag);
		unlisted.add(tag);
		if (!bankOpen())
		{
			bankClosed();
		}
		open();
		return bankTagsOn();
	}

	/** Opens the last setup's tab now, or the next time the bank opens. */
	void open()
	{
		pending = tag != null;
		if (bankOpen())
		{
			bankOpened();
		}
	}

	/** Lets go of the last setup. Its tab stays: it's the player's to keep or delete. */
	void clear()
	{
		tag = null;
		pending = false;
	}

	/** A setup's own tab, in the characters Bank Tags allows. */
	static String tabName(String name)
	{
		return Text.standardize(EACH + name.replaceAll("[</>:,]", "").replaceAll("\\s+", " ").trim());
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

	@Subscribe
	public void onWidgetClosed(WidgetClosed e)
	{
		if (e.getGroupId() == InterfaceID.BANKMAIN && e.isUnload())
		{
			bankClosed();
		}
	}

	void bankOpened()
	{
		if (pending && bankTagsOn())
		{
			pending = false;
			bankTags.openBankTag(tag, BankTagsService.OPTION_ALLOW_MODIFICATIONS | BankTagsService.OPTION_ITEMS_NOT_IN_LAYOUT_AT_BOTTOM);
		}
	}

	void bankClosed()
	{
		List<String> tabs = new ArrayList<>(tabs());
		unlisted.removeAll(tabs);
		if (tabs.addAll(unlisted))
		{
			saveTabs(tabs);
		}
		unlisted.clear();
	}

	private void register(String tab)
	{
		if (registered.add(tab))
		{
			registerVersions(tab);
		}
	}

	/** Whether a bank item stands in for one in the setup: its first banked version (doses, charges), when the one sent isn't banked. */
	static boolean standsIn(int id, Collection<Integer> wanted, IntFunction<Collection<Integer>> versions, IntPredicate banked)
	{
		return wanted.stream().anyMatch(w -> !banked.test(w)
			&& versions.apply(w).stream().filter(banked::test).findFirst().filter(v -> v == id).isPresent());
	}

	private boolean standsIn(String tab, int itemId)
	{
		ItemContainer bank = client.getItemContainer(InventoryID.BANK);
		Layout layout = bankTags.getActiveLayout();
		if (bank == null || layout == null || !tab.equals(layout.getTag()))
		{
			return false;
		}
		List<Integer> wanted = Arrays.stream(layout.getLayout()).filter(i -> i > 0).boxed().collect(Collectors.toList());
		return standsIn(itemManager.canonicalize(itemId), wanted, i -> ItemVariationMapping.getVariations(ItemVariationMapping.map(i)), bank::contains);
	}

	void registerVersions(String tab)
	{
		tagManager.registerTag(tab, itemId -> standsIn(tab, itemId));
	}

	void unregister(String tab)
	{
		tagManager.unregisterTag(tab);
	}

	/** The tab's items, layout and picture, in place of what it had. */
	void save(Layout layout, int icon)
	{
		tagManager.removeTag(tag);
		Arrays.stream(layout.getLayout()).filter(i -> i > 0).distinct().forEach(i -> tagManager.addTag(i, tag, false));
		layoutManager.saveLayout(layout);
		configManager.setConfiguration(BankTagsPlugin.CONFIG_GROUP, BankTagsPlugin.TAG_ICON_PREFIX + tag, icon);
	}

	List<String> tabs()
	{
		String tabs = configManager.getConfiguration(BankTagsPlugin.CONFIG_GROUP, BankTagsPlugin.TAG_TABS_CONFIG);
		return tabs == null ? new ArrayList<>() : Text.fromCSV(tabs);
	}

	void saveTabs(List<String> tabs)
	{
		configManager.setConfiguration(BankTagsPlugin.CONFIG_GROUP, BankTagsPlugin.TAG_TABS_CONFIG, Text.toCSV(tabs));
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
