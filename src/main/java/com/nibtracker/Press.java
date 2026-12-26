package com.nibtracker;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.AbstractAction;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/** A part of the panel that's drawn rather than laid out, as wide as it's given; pressed with the mouse, Enter or Space when it does something. */
abstract class Press extends JComponent
{
	private final int height;
	private final int radius;
	/* An icon that may arrive after the part is drawn (an item still loading). */
	Icon picture;
	boolean hovered;

	Press(int height, int radius, Runnable run)
	{
		this.height = height;
		this.radius = radius;
		if (run == null)
		{
			return;
		}
		setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseEntered(MouseEvent e)
			{
				hovered = true;
				repaint();
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				hovered = false;
				repaint();
			}
		});
		onClick(this, run);
		setFocusable(true);
		addFocusListener(new FocusAdapter()
		{
			@Override
			public void focusGained(FocusEvent e)
			{
				repaint();
			}

			@Override
			public void focusLost(FocusEvent e)
			{
				repaint();
			}
		});
		getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "press");
		getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "press");
		getActionMap().put("press", new AbstractAction()
		{
			@Override
			public void actionPerformed(ActionEvent e)
			{
				run.run();
			}
		});
	}

	abstract void draw(Graphics2D g, int w, int h);

	/** Takes an icon now or later, and draws it. */
	void picture(Icon icon)
	{
		picture = icon;
		repaint();
	}

	@Override
	public Dimension getPreferredSize()
	{
		return isPreferredSizeSet() ? super.getPreferredSize() : new Dimension(1, height);
	}

	@Override
	public Dimension getMinimumSize()
	{
		return getPreferredSize();
	}

	@Override
	protected void paintComponent(Graphics g)
	{
		Graphics2D g2 = (Graphics2D) g.create();
		Look.smooth(g2);
		draw(g2, getWidth(), getHeight());
		if (isFocusOwner())
		{
			Look.box(g2, 0, 0, getWidth(), getHeight(), radius, null, Look.ACCENT);
		}
		g2.dispose();
	}

	/** The one thing to do on a card. */
	static Press main(String text, Runnable run)
	{
		return new Press(30, Look.BUTTON_RADIUS, run)
		{
			@Override
			void draw(Graphics2D g, int w, int h)
			{
				Look.mainButton(g, w, h, hovered);
				Look.text(g, Look.BUTTON, Look.ON_ACCENT, text, (w - Look.width(Look.BUTTON, text)) / 2, h / 2.0 + 4.2);
			}
		};
	}

	static Press button(String text, Runnable run)
	{
		return button(text, null, 30, run);
	}

	/** A quieter button: an outline, with a mark before its text when there is one. */
	static Press button(String text, Look.Mark mark, int height, Runnable run)
	{
		return new Press(height, Look.BUTTON_RADIUS, run)
		{
			@Override
			void draw(Graphics2D g, int w, int h)
			{
				Color c = hovered ? Look.FG : Look.FG_2;
				Look.box(g, 0, 0, w, h, Look.BUTTON_RADIUS, hovered ? Look.TILE_HI : null, hovered ? Look.LINE_HI : Look.LINE);
				String shown = Look.cut(Look.SMALL, text, w - (mark == null ? 12 : 28));
				double tw = Look.width(Look.SMALL, shown), x = (w - tw - (mark == null ? 0 : 16)) / 2;
				if (mark != null)
				{
					Look.mark(g, mark, x, h / 2.0 - 6, c);
					x += 16;
				}
				Look.text(g, Look.SMALL, c, shown, x, h / 2.0 + 4);
			}
		};
	}

	/** A small play button, for a run in a list. */
	static Press play(Runnable run)
	{
		Press p = new Press(28, Look.BUTTON_RADIUS, run)
		{
			@Override
			void draw(Graphics2D g, int w, int h)
			{
				Look.box(g, 0, 0, w, h, Look.BUTTON_RADIUS, hovered ? Look.LINE_HI : Look.TILE_HI, Look.ACCENT);
				Look.mark(g, Look.Mark.PLAY, w / 2.0 - 6, h / 2.0 - 6, Look.FLAME);
			}
		};
		p.setPreferredSize(new Dimension(28, 28));
		return p;
	}

	/**
	 * Runs when the left button is released anywhere over the component. Swing's own "clicked" is dropped if the mouse
	 * moves even a pixel between press and release, which made small parts feel like they needed pinpoint clicks.
	 * The action runs after the event is done, as it usually rebuilds the panel (and this component with it).
	 */
	static void onClick(JComponent c, Runnable action)
	{
		c.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseReleased(MouseEvent e)
			{
				if (SwingUtilities.isLeftMouseButton(e) && c.contains(e.getPoint()))
				{
					SwingUtilities.invokeLater(action);
				}
			}
		});
	}
}
