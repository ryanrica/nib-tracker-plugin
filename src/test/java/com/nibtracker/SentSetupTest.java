package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.runelite.client.plugins.banktags.BankTag;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.tabs.Layout;
import org.junit.Test;

/** A gear setup sent from the website, kept as a tag tab in the bank by RuneLite's Bank Tags plugin. */
public class SentSetupTest
{
	/* A pendant with five charges: one with fewer is a number lower. */
	private static final int PENDANT = 5;
	private final List<String> did = new ArrayList<>();
	private boolean bankOpen;
	private boolean bankTags = true;
	private String active, mine = "", last = "", bank = "", owner = "", away = "", account;
	private final List<String> tagged = new ArrayList<>();
	private List<String> tabs = new ArrayList<>(Arrays.asList("herbs"));
	private NibTrackerConfig.SentTabs sentTabs = NibTrackerConfig.SentTabs.ONE;

	private final BankTagsService service = new BankTagsService()
	{
		@Override
		public void openBankTag(String tag, int options)
		{
			did.add("open " + tag);
			active = tag;
		}

		@Override
		public void closeBankTag()
		{
			did.add("close");
			active = null;
		}

		@Override
		public String getActiveTag()
		{
			return active;
		}

		@Override
		public BankTag getActiveBankTag()
		{
			return null;
		}

		@Override
		public Layout getActiveLayout()
		{
			return null;
		}
	};

	private final SentSetup setup = new SentSetup(null, null, service, null, null, null, null, new NibTrackerConfig()
	{
		@Override
		public SentTabs sentTabs()
		{
			return sentTabs;
		}

		@Override
		public String sentTabNames()
		{
			return mine;
		}

		@Override
		public void sentTabNames(String names)
		{
			mine = names;
		}

		@Override
		public String sentTab()
		{
			return last;
		}

		@Override
		public void sentTab(String name)
		{
			last = name;
		}

		@Override
		public String sentBankTabs()
		{
			return bank;
		}

		@Override
		public void sentBankTabs(String names)
		{
			bank = names;
		}

		@Override
		public String sentAccount()
		{
			return owner;
		}

		@Override
		public void sentAccount(String account)
		{
			owner = account;
		}

		@Override
		public String sentAway()
		{
			return away;
		}

		@Override
		public void sentAway(String tabs)
		{
			away = tabs;
		}
	}, new ItemVersions(null)
	{
		@Override
		List<Integer> of(int item)
		{
			return versions(item);
		}
	})
	{
		@Override
		boolean bankOpen()
		{
			return bankOpen;
		}

		@Override
		String account()
		{
			return account;
		}

		@Override
		boolean bankTagsOn()
		{
			return bankTags;
		}

		@Override
		void save(Layout l, int icon)
		{
			tagged.add(l.getTag());
			did.add("save " + l.getTag() + " " + Arrays.toString(l.getLayout()) + " " + icon);
		}

		@Override
		void remove(String tab)
		{
			tagged.remove(tab);
			did.add("remove " + tab);
		}

		@Override
		boolean taken(String tab)
		{
			return tabs.contains(tab) || tagged.contains(tab);
		}

		@Override
		List<String> tabs()
		{
			return tabs;
		}

		@Override
		void saveTabs(List<String> t)
		{
			tabs = t;
		}

		@Override
		void retag(String tab, int was, int now)
		{
			did.add(tab + ": " + now + " for " + was);
		}

		@Override
		void keep(Layout l)
		{
			did.add("keep " + l.getTag());
		}

		@Override
		void registerVersions(String tab)
		{
			did.add("register " + tab);
		}

		@Override
		void unregister(String tab)
		{
			did.add("unregister " + tab);
		}
	};

	private static Map<Integer, Integer> cells(int... v)
	{
		Map<Integer, Integer> m = new TreeMap<>();
		for (int i = 0; i < v.length; i += 2)
		{
			m.put(v[i], v[i + 1]);
		}
		return m;
	}

	private void openBank()
	{
		bankOpen = true;
		setup.bankOpened();
	}

	private void closeBank()
	{
		bankOpen = false;
		active = null;
		setup.bankClosed();
	}

	private static Map<Integer, Integer> gear()
	{
		return cells(0, 11864, 16, 9185);
	}

	@Test
	public void isATabNamedAfterTheBossThatOpensOnceAndStays()
	{
		assertTrue(setup.show("Vorkath", 21992, cells(0, 11864, 3, 385)));
		assertEquals(Arrays.asList("save vorkath [11864, -1, -1, 385] 21992", "register vorkath"), did);
		assertEquals(Arrays.asList("herbs", "vorkath"), tabs);
		openBank();
		assertEquals("vorkath", active);
		closeBank();
		openBank();
		assertEquals(null, active); // Bank Tags has it from here
		assertEquals(Arrays.asList("herbs", "vorkath"), tabs);
	}

	@Test
	public void theWeaponIsItsPictureWhenThereIsNoPet()
	{
		setup.show("Vorkath", 0, gear());
		assertTrue(did.toString(), did.get(0).endsWith(" 9185"));
	}

	@Test
	public void theNextBossTakesTheTabsPlace()
	{
		setup.show("Vorkath", 1, gear());
		tabs = new ArrayList<>(Arrays.asList("vorkath", "herbs")); // the player moved it to the top
		setup.show("Zulrah", 2, gear());
		assertEquals(Arrays.asList("zulrah", "herbs"), tabs);
		assertTrue(did.toString(), did.containsAll(Arrays.asList("unregister vorkath", "remove vorkath")));
		openBank();
		assertEquals("zulrah", active);
	}

	@Test
	public void sendingTheSameBossAgainKeepsItsTab()
	{
		setup.show("Vorkath", 1, gear());
		setup.show("Vorkath", 1, gear());
		assertEquals(Arrays.asList("herbs", "vorkath"), tabs);
		assertFalse(did.toString(), did.contains("remove vorkath"));
	}

	@Test
	public void neverWritesToATabOfThePlayersOwn()
	{
		tabs = new ArrayList<>(Arrays.asList("herbs", "vorkath"));
		tagged.add("zulrah"); // tagged items, with no tab
		setup.show("Vorkath", 1, gear());
		assertEquals("vorkath nib", setup.tab());
		assertEquals(Arrays.asList("herbs", "vorkath", "vorkath nib"), tabs);
		setup.show("Zulrah", 2, gear());
		assertEquals(Arrays.asList("herbs", "vorkath", "zulrah nib"), tabs);
		assertTrue(did.toString(), did.stream().noneMatch(d -> d.equals("remove vorkath") || d.startsWith("save vorkath [") || d.startsWith("save zulrah [")));
	}

	@Test
	public void aTabDeletedAndMadeAgainByThePlayerIsTheirs()
	{
		setup.show("Vorkath", 1, gear());
		tabs = new ArrayList<>(Arrays.asList("herbs"));
		setup.show("Zulrah", 1, gear());
		assertFalse(did.toString(), did.contains("remove vorkath"));
		tabs.add("vorkath");
		setup.show("Vorkath", 1, gear());
		assertEquals("vorkath nib", setup.tab());
	}

	@Test
	public void eachBossCanHaveATabOfItsOwn()
	{
		sentTabs = NibTrackerConfig.SentTabs.EACH;
		setup.show("Vorkath", 1, gear());
		setup.show("Zulrah: <Magic>, 2/2", 1, gear());
		setup.show("vorkath", 1, gear());
		assertEquals(Arrays.asList("herbs", "vorkath", "zulrah magic 22"), tabs);
		openBank();
		assertEquals("vorkath", active);
		closeBank();
		sentTabs = NibTrackerConfig.SentTabs.ONE; // the tabs made one a boss stay
		setup.show("Barrows", 1, gear());
		assertEquals(Arrays.asList("herbs", "vorkath", "zulrah magic 22", "barrows"), tabs);
		setup.show("Hydra", 1, gear());
		assertEquals(Arrays.asList("herbs", "vorkath", "zulrah magic 22", "hydra"), tabs);
	}

	@Test
	public void changesMadeWithTheBankOpenJoinTheListAsItCloses()
	{
		setup.show("Vorkath", 1, gear());
		bankOpen = true;
		setup.show("Zulrah", 1, gear());
		setup.show("Hydra", 1, gear());
		assertEquals("hydra", active);
		assertEquals(Arrays.asList("herbs", "vorkath"), tabs);
		assertFalse(did.toString(), did.contains("remove vorkath"));
		tabs = new ArrayList<>(Arrays.asList("vorkath", "herbs", "runes")); // Bank Tags saves its own list meanwhile
		closeBank();
		assertEquals(Arrays.asList("hydra", "herbs", "runes"), tabs);
		assertTrue(did.toString(), did.containsAll(Arrays.asList("remove vorkath", "remove zulrah")));
	}

	@Test
	public void backToTheSameBossWithTheBankOpenKeepsIt()
	{
		setup.show("Vorkath", 1, gear());
		bankOpen = true;
		setup.show("Zulrah", 1, gear());
		setup.show("Vorkath", 1, gear());
		closeBank();
		assertEquals(Arrays.asList("herbs", "vorkath"), tabs);
		assertFalse(did.toString(), did.contains("remove vorkath"));
	}

	@Test
	public void aTabThePlayerDeletedStaysDeleted()
	{
		setup.show("vorkath", 1, gear());
		openBank();
		tabs = new ArrayList<>(Arrays.asList("herbs"));
		closeBank();
		openBank();
		assertEquals(Arrays.asList("herbs"), tabs);
	}

	@Test
	public void opensAgainFromThePanel()
	{
		bankOpen = true;
		setup.show("vorkath", 1, gear());
		active = null;
		setup.open();
		assertEquals("vorkath", active);
		closeBank();
		setup.open();
		assertEquals(null, active);
		openBank();
		assertEquals("vorkath", active);
	}

	private static List<SentSetup.Tab> wholeBank(String... names)
	{
		List<SentSetup.Tab> tabs = new ArrayList<>();
		for (String name : names)
		{
			tabs.add(new SentSetup.Tab(name, 995, new int[]{995, 0, 385}));
		}
		return tabs;
	}

	@Test
	public void aWholeBankIsATabForEachPartAndOpensOnTheFirst()
	{
		assertTrue(setup.showBank(wholeBank("Most used", "Gear", "Not used")));
		assertEquals("save most used [995, -1, 385] 995", did.get(0));
		assertEquals(Arrays.asList("herbs", "most used", "gear", "not used"), tabs);
		assertEquals(3, setup.bankTabs());
		openBank();
		assertEquals("most used", active);
		closeBank();
		openBank();
		assertEquals(null, active);
		setup.openBank();
		assertEquals("most used", active);
	}

	@Test
	public void theNextWholeBankReplacesOnlyTheLastOnesTabs()
	{
		setup.show("Vorkath", 1, gear());
		setup.showBank(wholeBank("Most used", "Gear", "Not used"));
		did.clear();
		setup.showBank(wholeBank("Most used", "Gear", "Skilling"));
		assertEquals(Arrays.asList("herbs", "vorkath", "skilling", "most used", "gear"), sorted(tabs, "herbs", "vorkath", "skilling", "most used", "gear"));
		assertFalse(tabs.contains("not used"));
		assertTrue(did.toString(), did.contains("remove not used"));
		assertFalse(did.toString(), did.contains("remove vorkath") || did.contains("remove gear"));
		setup.show("Zulrah", 1, gear()); // a boss still takes the last boss's place, not the bank's
		assertFalse(tabs.contains("vorkath"));
		assertTrue(tabs.containsAll(Arrays.asList("most used", "gear", "skilling", "zulrah")));
	}

	private static List<String> sorted(List<String> tabs, String... as)
	{
		assertEquals(as.length, tabs.size());
		assertTrue(tabs.toString(), tabs.containsAll(Arrays.asList(as)));
		return Arrays.asList(as);
	}

	@Test
	public void aWholeBankNeverWritesToAnotherTab()
	{
		tabs = new ArrayList<>(Arrays.asList("herbs", "gear"));
		setup.show("Skilling", 1, gear()); // a tab made here, but by something else
		did.clear();
		setup.showBank(wholeBank("Gear", "Skilling", "Gear"));
		assertEquals(Arrays.asList("herbs", "gear", "skilling", "gear nib", "skilling nib", "gear nib nib"), tabs);
		assertTrue(did.toString(), did.stream().noneMatch(d -> d.startsWith("save gear [") || d.startsWith("save skilling [")));
		setup.showBank(wholeBank("Gear", "Skilling"));
		assertEquals(Arrays.asList("herbs", "gear", "skilling", "gear nib", "skilling nib"), tabs);
		setup.show("Gear", 1, gear()); // and a boss's gear never takes the bank's
		assertEquals("gear nib nib", setup.tab());
	}

	@Test
	public void aWholeBankSentWithTheBankOpenJoinsTheListAsItCloses()
	{
		setup.showBank(wholeBank("Most used", "Gear"));
		openBank();
		setup.showBank(wholeBank("Most used", "Supplies"));
		assertEquals("most used", active);
		assertEquals(Arrays.asList("herbs", "most used", "gear"), tabs);
		closeBank();
		assertEquals(Arrays.asList("herbs", "most used", "supplies"), tabs);
	}

	@Test
	public void aBankTabThePlayerDeletedIsNotCounted()
	{
		setup.showBank(wholeBank("Most used", "Gear"));
		tabs.remove("most used");
		assertEquals(1, setup.bankTabs());
		setup.openBank();
		openBank();
		assertEquals("gear", active);
	}

	@Test
	public void waitsWhileBankTagsIsOff()
	{
		bankTags = false;
		bankOpen = true;
		assertFalse(setup.show("vorkath", 1, gear()));
		assertEquals(null, active);
		bankTags = true;
		setup.bankOpened();
		assertEquals("vorkath", active);
	}

	@Test
	public void switchingOffLeavesTheTabToThePlayer()
	{
		setup.show("vorkath", 1, gear());
		setup.clear();
		setup.stop();
		openBank();
		assertEquals(null, active);
		assertEquals(Arrays.asList("herbs", "vorkath"), tabs);
		assertEquals("unregister vorkath", did.get(did.size() - 1));
	}

	private boolean login(String who)
	{
		account = who;
		return setup.login();
	}

	private void assertTabs(String... names)
	{
		assertEquals(Arrays.asList(names), tabs);
	}

	@Test
	public void eachAccountSeesItsOwnTabs()
	{
		tabs = new ArrayList<>(Arrays.asList("herbs", "runes"));
		assertFalse(login("main"));
		setup.show("Vorkath", 1, gear());
		setup.showBank(wholeBank("Most used", "Gear"));
		tabs = new ArrayList<>(Arrays.asList("vorkath", "herbs", "most used", "gear", "runes")); // the player's own order
		did.clear();
		assertTrue(login("iron"));
		assertTabs("herbs", "runes");
		assertEquals(null, setup.tab());
		assertEquals(0, setup.bankTabs());
		setup.show("Zulrah", 1, gear());
		setup.showBank(wholeBank("Skilling"));
		assertTabs("herbs", "runes", "zulrah", "skilling");
		login("main");
		assertTabs("vorkath", "herbs", "most used", "gear", "runes");
		assertEquals(2, setup.bankTabs());
		assertTrue(did.toString(), did.stream().noneMatch(d -> d.startsWith("remove")));
		setup.show("Hydra", 1, gear()); // still in place of the main's last boss
		assertTabs("hydra", "herbs", "most used", "gear", "runes");
		login("iron");
		assertTabs("herbs", "runes", "zulrah", "skilling");
		assertFalse(login("iron"));
	}

	@Test
	public void theSameBossOnTwoAccountsIsTwoTabs()
	{
		login("main");
		setup.show("Vorkath", 1, gear());
		login("iron");
		setup.show("Vorkath", 1, gear());
		assertTabs("herbs", "vorkath nib");
		login("main");
		assertTabs("herbs", "vorkath");
	}

	@Test
	public void theFirstAccountToPlayGetsTheTabsFromBefore()
	{
		setup.show("Vorkath", 1, gear());
		login("main");
		assertTabs("herbs", "vorkath");
		assertEquals("vorkath", setup.tab());
		login("iron");
		assertTabs("herbs");
		login("main");
		assertTabs("herbs", "vorkath");
	}

	@Test
	public void thePlayersOwnChangesHoldForEveryAccount()
	{
		login("main");
		setup.show("Vorkath", 1, gear());
		setup.showBank(wholeBank("Gear"));
		tabs.remove("gear");
		login("iron");
		tabs = new ArrayList<>(Arrays.asList("runes", "vorkath")); // deleted one, made two, one named as the main's
		login("main");
		assertTabs("runes", "vorkath");
		setup.show("Zulrah", 1, gear());
		assertTabs("runes", "vorkath", "zulrah");
		assertFalse(did.toString(), did.contains("remove vorkath"));
		login("iron");
		assertTabs("runes", "vorkath");
	}

	@Test
	public void aTabKeepsItsPlaceWhenTheOneBeforeItIsGone()
	{
		login("main");
		tabs = new ArrayList<>(Arrays.asList("herbs", "runes", "food"));
		setup.show("Vorkath", 1, gear());
		tabs = new ArrayList<>(Arrays.asList("herbs", "runes", "vorkath", "food"));
		login("iron");
		tabs.remove("runes");
		login("main");
		assertTabs("herbs", "vorkath", "food");
	}

	@Test
	public void withTheBankOpenTheTabsChangeAsItCloses()
	{
		login("main");
		setup.show("Vorkath", 1, gear());
		openBank();
		login("iron");
		assertTabs("herbs", "vorkath");
		closeBank();
		assertTabs("herbs");
	}

	@Test
	public void switchedOffEveryAccountsTabsAreBackInTheList()
	{
		login("main");
		setup.show("Vorkath", 1, gear());
		setup.showBank(wholeBank("Gear"));
		login("iron");
		setup.show("Zulrah", 1, gear());
		setup.stop();
		assertEquals(4, tabs.size());
		assertTrue(tabs.toString(), tabs.containsAll(Arrays.asList("herbs", "vorkath", "gear", "zulrah")));
		tabs.remove("gear");
		login("iron");
		assertTabs("herbs", "zulrah");
		login("main");
		assertTabs("herbs", "vorkath");
	}

	@Test
	public void noOneElsesListIsWrittenWithoutATabToMove()
	{
		tabs = Collections.unmodifiableList(tabs);
		List<String> before = tabs;
		login("main");
		login("iron");
		login(null);
		setup.stop();
		assertTrue(tabs == before);
	}

	@Test
	public void looksAfterItsTabsFromAnotherDay()
	{
		mine = "vorkath,zulrah,hydra";
		tabs = new ArrayList<>(Arrays.asList("herbs", "vorkath", "zulrah", "barrows"));
		setup.start();
		assertEquals(Arrays.asList("register vorkath", "register zulrah"), did);
	}

	@Test
	public void oneOtherVersionStandsInForAnItemThatIsNotInTheBank()
	{
		List<Integer> wanted = Arrays.asList(2434, 385); // Prayer potion(4), shark
		List<Integer> bank = new ArrayList<>(Arrays.asList(139, 141, 385));
		assertTrue(SentSetup.standsIn(139, wanted, this::versions, bank::contains)); // Prayer potion(3), with no (4) banked
		assertFalse(SentSetup.standsIn(141, wanted, this::versions, bank::contains));
		assertFalse(SentSetup.standsIn(995, wanted, this::versions, bank::contains));
		bank.add(2434);
		assertFalse(SentSetup.standsIn(139, wanted, this::versions, bank::contains));
	}

	private String fit(Layout l, Integer... banked)
	{
		did.clear();
		setup.fit(l, new HashSet<>(Arrays.asList(banked)));
		return Arrays.toString(l.getLayout()) + " " + did;
	}

	@Test
	public void aUsedOneGetsTheSquareOfTheOneThatWasSent()
	{
		Layout l = new Layout("trees", new int[]{PENDANT, -1, 952, 385, 385});
		assertEquals("[5, -1, 952, 385, 385] []", fit(l, PENDANT, PENDANT - 2, 952, 385));
		assertEquals("The next one down, of a few.", "[4, -1, 952, 385, 385] [trees: 4 for 5, keep trees]", fit(l, PENDANT - 1, PENDANT - 2, 952));
		assertEquals("[4, -1, 952, 385, 385] []", fit(l, PENDANT - 1, PENDANT - 2, 952));
		assertEquals("[2, -1, 952, 385, 385] [trees: 2 for 4, keep trees]", fit(l, PENDANT - 3, 952));
		assertEquals("None in the bank.", "[2, -1, 952, 385, 385] []", fit(l, 952));
		assertEquals("One with more again, while another is banked.", "[5, -1, 952, 385, 385] [trees: 5 for 2, keep trees]", fit(l, PENDANT, PENDANT - 3));
	}

	@Test
	public void versionsWithSquaresOfTheirOwnStayThere()
	{
		Layout l = new Layout("jewellery", new int[]{PENDANT, PENDANT - 1, PENDANT - 2});
		assertEquals("[5, 4, 3] []", fit(l, PENDANT - 1, PENDANT - 2));
		assertEquals("Only one of them gets the one that's left.", "[1, 4, 3] [jewellery: 1 for 5, keep jewellery]", fit(l, PENDANT - 4));
	}

	private List<Integer> versions(int id)
	{
		return id == 2434 ? Arrays.asList(2434, 139, 141, 143) : id <= PENDANT ? IntStream.rangeClosed(1, PENDANT).map(i -> PENDANT + 1 - i).boxed().sorted(Comparator.comparing(v -> v != id)).collect(Collectors.toList()) : Collections.singletonList(id);
	}
}
