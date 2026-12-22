package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.runelite.client.plugins.banktags.BankTag;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.tabs.Layout;
import org.junit.Test;

/** A gear setup sent from the website, opened in the bank through RuneLite's Bank Tags plugin. */
public class SentSetupTest
{
	private final List<String> did = new ArrayList<>();
	private boolean bankOpen;
	private boolean bankTags = true;
	private String active;

	private final BankTagsService service = new BankTagsService()
	{
		@Override
		public void openBankTag(String tag, int options)
		{
			did.add("open");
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

	private final SentSetup setup = new SentSetup(null, null, service, null, null, null)
	{
		@Override
		boolean bankOpen()
		{
			return bankOpen;
		}

		@Override
		boolean bankTagsOn()
		{
			return bankTags;
		}

		@Override
		void save(Layout l)
		{
			did.add("save " + Arrays.toString(l.getLayout()));
		}

		@Override
		void unsave()
		{
			did.add("unsave");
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

	@Test
	public void opensOnceTheNextTimeTheBankOpens()
	{
		assertTrue(setup.show("vorkath", cells(0, 11864, 3, 385)));
		assertEquals(0, did.size());
		bankOpen = true;
		setup.bankOpened();
		assertEquals(Arrays.asList("save [11864, -1, -1, 385]", "open"), did);
		active = null; // the player picks another tab, closes the bank and comes back
		setup.bankOpened();
		assertEquals(2, did.size());
	}

	@Test
	public void opensStraightAwayInAnOpenBankAndAgainFromThePanel()
	{
		bankOpen = true;
		setup.show("vorkath", cells(0, 11864));
		assertEquals(SentSetup.TAG, active);
		active = null;
		setup.open();
		assertEquals(SentSetup.TAG, active);
		bankOpen = false;
		active = null;
		setup.open();
		assertEquals(null, active);
		bankOpen = true;
		setup.bankOpened();
		assertEquals(SentSetup.TAG, active);
	}

	@Test
	public void waitsWhileBankTagsIsOff()
	{
		bankTags = false;
		bankOpen = true;
		assertFalse(setup.show("vorkath", cells(0, 11864)));
		assertEquals(0, did.size());
		bankTags = true;
		setup.bankOpened();
		assertEquals(SentSetup.TAG, active);
	}

	@Test
	public void leavesNothingBehind()
	{
		bankOpen = true;
		setup.show("vorkath", cells(0, 11864));
		did.clear();
		setup.clear();
		assertEquals(Arrays.asList("close", "unsave"), did);
		did.clear();
		setup.clear();
		assertEquals(0, did.size());
	}

	@Test
	public void closesTheBankWithItsTabOpenSoBankTagsForgetsIt()
	{
		bankOpen = true;
		setup.show("vorkath", cells(0, 11864));
		setup.bankClosing();
		bankOpen = false;
		active = null; // Bank Tags forgets the open tab, but not which one to open next time
		did.clear();
		setup.clear();
		assertEquals(Arrays.asList("close", "unsave"), did);
	}

	@Test
	public void leavesThePlayersOwnTabOpen()
	{
		bankOpen = true;
		setup.show("vorkath", cells(0, 11864));
		active = "herbs";
		did.clear();
		setup.clear();
		assertEquals(Arrays.asList("unsave"), did);
		assertEquals("herbs", active);
	}

	@Test
	public void aTabLeftFromTheLastSessionIsClosed()
	{
		active = SentSetup.TAG; // Bank Tags opened the tab it remembered
		bankOpen = true;
		setup.bankOpened();
		assertEquals(Arrays.asList("close", "unsave"), did);
	}

	@Test
	public void anotherVersionOfAnItemCountsOnlyWhenTheOneSentIsNotInTheBank()
	{
		Set<Integer> wanted = new HashSet<>(Arrays.asList(2434, 385)); // Prayer potion(4), shark
		Set<Integer> bank = new HashSet<>(Arrays.asList(139, 141, 385));
		assertTrue(SentSetup.tagged(385, wanted, this::base, bank::contains));
		assertTrue(SentSetup.tagged(139, wanted, this::base, bank::contains)); // Prayer potion(3), with no (4) banked
		assertFalse(SentSetup.tagged(995, wanted, this::base, bank::contains));
		bank.add(2434);
		assertTrue(SentSetup.tagged(2434, wanted, this::base, bank::contains));
		assertFalse(SentSetup.tagged(139, wanted, this::base, bank::contains));
	}

	private int base(int id)
	{
		return id == 139 || id == 141 ? 2434 : id;
	}
}
