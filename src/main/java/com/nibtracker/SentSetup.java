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
 * What the player sent from the website for their bank, kept as tag tabs by RuneLite's own Bank Tags plugin: the same tags,
 * layout and tab its own Import tag tab makes. A gear setup is one tab, named after the boss; a whole bank is a few. It keeps
 * a list of the tabs it made and writes to no other: where the player has a tab of that name already, this one gets another.
 * Client thread only.
 */
@Singleton
class SentSetup
{
	/* After a tab's name when the player has one of that name. */
	private static final String OURS = " nib";
	/* Where the website puts the weapon: the third row's first cell. */
	private static final int WEAPON_CELL = 16;

	/** One tab of a whole bank: its cells in order, eight to a row, 0 where one is empty. */
	static final class Tab
	{
		final String name;
		final int icon;
		final int[] cells;

		Tab(String name, int icon, int[] cells)
		{
			this.name = name;
			this.icon = icon;
			this.cells = cells;
		}
	}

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
	/* The tab to open as soon as the bank does, or null. */
	private String pending;
	/* Tabs made with the bank open: Bank Tags saves its own copy of the list until the bank closes, so they join it then. */
	private final Set<String> unlisted = new LinkedHashSet<>();
	/* Replaced tabs, taken away as the bank closes for the same reason. */
	private final Set<String> dropped = new LinkedHashSet<>();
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
		mine().forEach(this::register);
	}

	void stop()
	{
		bankClosed();
		registered.forEach(this::unregister);
		registered.clear();
	}

	/** Saves a setup as a tab and opens it with the bank. False when Bank Tags is off. */
	boolean show(String name, int icon, Map<Integer, Integer> cells)
	{
		Set<String> mine = mine(), bank = bankTabs(mine), others = new LinkedHashSet<>(mine);
		others.removeAll(bank);
		tag = freeName(tabName(name), others);
		boolean one = config.sentTabs() == NibTrackerConfig.SentTabs.ONE;
		String last = config.sentTab();
		if (one && !last.equals(tag) && mine.remove(last))
		{
			dropped.add(last);
			unlisted.remove(last);
		}
		dropped.remove(tag);
		mine.add(tag);
		config.sentTabNames(Text.toCSV(mine));
		if (one || last.equals(tag))
		{
			config.sentTab(one ? tag : "");
		}
		Layout layout = new Layout(tag);
		cells.forEach((cell, item) -> layout.setItemAtPos(item, cell));
		save(layout, icon > 0 ? icon : cells.getOrDefault(WEAPON_CELL, cells.values().iterator().next()));
		register(tag);
		unlisted.add(tag);
		listed(tag);
		return bankTagsOn();
	}

	/**
	 * Saves a whole bank as tabs, in place of the ones the last whole bank made, and opens the first with the bank. A boss's
	 * tab is left alone. False when Bank Tags is off.
	 */
	boolean showBank(List<Tab> tabs)
	{
		Set<String> mine = mine(), last = bankTabs(mine), now = new LinkedHashSet<>();
		for (Tab t : tabs)
		{
			String name = freeName(tabName(t.name), last);
			while (now.contains(name))
			{
				name = freeName(name + OURS, last);
			}
			now.add(name);
			Layout layout = new Layout(name);
			for (int cell = 0; cell < t.cells.length; cell++)
			{
				if (t.cells[cell] > 0)
				{
					layout.setItemAtPos(t.cells[cell], cell);
				}
			}
			save(layout, t.icon);
			register(name);
		}
		last.removeAll(now);
		mine.removeAll(last);
		mine.addAll(now);
		config.sentTabNames(Text.toCSV(mine));
		config.sentBankTabs(Text.toCSV(now));
		dropped.addAll(last);
		dropped.removeAll(now);
		unlisted.removeAll(last);
		unlisted.addAll(now);
		listed(now.iterator().next());
		return bankTagsOn();
	}

	/** Puts new tabs in the player's list, now or as the bank closes, and opens one. */
	private void listed(String first)
	{
		if (!bankOpen())
		{
			bankClosed();
		}
		open(first);
	}

	/** Opens the last setup's tab now, or the next time the bank opens. */
	void open()
	{
		open(tag);
	}

	/** Opens the last whole bank's first tab now, or the next time the bank opens. */
	void openBank()
	{
		open(bankTabs(mine()).stream().findFirst().orElse(null));
	}

	private void open(String tab)
	{
		pending = tab;
		if (bankOpen())
		{
			bankOpened();
		}
	}

	/** Lets go of what was sent last. Its tabs stay: they're the player's to keep or delete. */
	void clear()
	{
		tag = null;
		pending = null;
	}

	/** The last setup's tab, or null. */
	String tab()
	{
		return tag;
	}

	/** How many tabs the last whole bank has that the player still keeps. */
	int bankTabs()
	{
		return bankTabs(mine()).size();
	}

	private Set<String> bankTabs(Set<String> mine)
	{
		Set<String> tabs = new LinkedHashSet<>(Text.fromCSV(config.sentBankTabs()));
		tabs.retainAll(mine);
		return tabs;
	}

	/** A tab's name, in the characters Bank Tags allows. */
	static String tabName(String name)
	{
		String clean = Text.standardize(name.replaceAll("[</>:,]", "").replaceAll("\\s+", " ").trim());
		return clean.isEmpty() ? "nib tracker" : clean;
	}

	/** The name, or another when the player has a tab or tags of that name. */
	private String freeName(String name, Set<String> mine)
	{
		String free = name;
		while (!mine.contains(free) && !dropped.contains(free) && taken(free))
		{
			free += OURS;
		}
		return free;
	}

	/** The tabs made here that the player still has. */
	private Set<String> mine()
	{
		Set<String> mine = new LinkedHashSet<>(Text.fromCSV(config.sentTabNames()));
		List<String> tabs = tabs();
		mine.removeIf(t -> !tabs.contains(t) && !unlisted.contains(t));
		return mine;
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
		if (pending != null && bankTagsOn())
		{
			String tab = pending;
			pending = null;
			bankTags.openBankTag(tab, BankTagsService.OPTION_ALLOW_MODIFICATIONS | BankTagsService.OPTION_ITEMS_NOT_IN_LAYOUT_AT_BOTTOM);
		}
	}

	void bankClosed()
	{
		List<String> tabs = new ArrayList<>(tabs());
		unlisted.removeAll(tabs);
		if (unlisted.isEmpty() && dropped.isEmpty())
		{
			return;
		}
		// A replaced tab's place in the list goes to the one that replaces it.
		int at = tabs.stream().filter(dropped::contains).findFirst().map(tabs::indexOf).orElse(tabs.size());
		tabs.addAll(at, unlisted);
		tabs.removeAll(dropped);
		saveTabs(tabs);
		dropped.forEach(this::drop);
		unlisted.clear();
		dropped.clear();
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

	/** The tab's items, layout and picture, in place of what it had. Items it keeps aren't written again: a whole bank has over a thousand. */
	void save(Layout layout, int icon)
	{
		String tag = layout.getTag();
		Set<Integer> items = Arrays.stream(layout.getLayout()).filter(i -> i > 0).boxed().collect(Collectors.toCollection(LinkedHashSet::new));
		tagManager.getItemsForTag(tag).stream().filter(i -> !items.contains(i)).forEach(i -> tagManager.removeTag(i, tag));
		items.forEach(i -> tagManager.addTag(i, tag, false));
		layoutManager.saveLayout(layout);
		configManager.setConfiguration(BankTagsPlugin.CONFIG_GROUP, BankTagsPlugin.TAG_ICON_PREFIX + tag, icon);
	}

	/** Takes a replaced tab's items, layout and picture away. */
	private void drop(String tab)
	{
		if (registered.remove(tab))
		{
			unregister(tab);
		}
		remove(tab);
	}

	void remove(String tab)
	{
		tagManager.removeTag(tab);
		layoutManager.removeLayout(tab);
		configManager.unsetConfiguration(BankTagsPlugin.CONFIG_GROUP, BankTagsPlugin.TAG_ICON_PREFIX + tab);
	}

	boolean taken(String tab)
	{
		return tabs().contains(tab) || !tagManager.getItemsForTag(tab).isEmpty();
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
