package com.nibtracker;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.function.Function;

/** A box on the game screen kept as a picture until what's in it changes, since the game asks for it every frame. */
final class Drawn
{
	private BufferedImage picture;
	private Object[] of;

	/** Shows what {@code draw} draws, drawing it again only when one of {@code now} differs from last time. */
	Dimension show(Graphics2D g, Function<Graphics2D, Dimension> draw, Object... now)
	{
		if (picture == null || !Arrays.equals(of, now))
		{
			// Its size is known once it's drawn, and is usually what it was: drawn again only when it isn't.
			BufferedImage to = picture == null ? empty(1, 1) : empty(picture.getWidth(), picture.getHeight());
			Dimension d = on(to, g, draw);
			if (d.width != to.getWidth() || d.height != to.getHeight())
			{
				to = empty(d.width, d.height);
				on(to, g, draw);
			}
			picture = to;
			of = now;
		}
		g.drawImage(picture, 0, 0, null);
		return new Dimension(picture.getWidth(), picture.getHeight());
	}

	/* Premultiplied, which is quicker to put on the screen. */
	private static BufferedImage empty(int width, int height)
	{
		return new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
	}

	private static Dimension on(BufferedImage image, Graphics2D like, Function<Graphics2D, Dimension> draw)
	{
		Graphics2D g = image.createGraphics();
		g.setRenderingHints(like.getRenderingHints());
		Dimension d = draw.apply(g);
		g.dispose();
		return d;
	}
}
