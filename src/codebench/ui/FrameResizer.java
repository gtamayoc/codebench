package codebench.ui;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

final class FrameResizer extends MouseAdapter {

    private static final int BORDER = 6;

    private final JFrame frame;
    private final int minW;
    private final int minH;
    private int zone;
    private Point dragStart;
    private Rectangle startBounds;

    FrameResizer(JFrame frame, int minW, int minH) {
        this.frame = frame;
        this.minW = minW;
        this.minH = minH;
    }

    void install() {
        frame.addMouseListener(this);
        frame.addMouseMotionListener(this);
    }

    @Override
    public void mouseMoved(MouseEvent e) {
        if (frame.getExtendedState() != Frame.NORMAL) {
            return;
        }
        int z = hitZone(e.getPoint());
        frame.setCursor(Cursor.getPredefinedCursor(cursorFor(z)));
    }

    @Override
    public void mousePressed(MouseEvent e) {
        if (!SwingUtilities.isLeftMouseButton(e) || frame.getExtendedState() != Frame.NORMAL) {
            return;
        }
        zone = hitZone(e.getPoint());
        if (zone != 0) {
            dragStart = e.getLocationOnScreen();
            startBounds = frame.getBounds();
        }
    }

    @Override
    public void mouseDragged(MouseEvent e) {
        if (dragStart == null || zone == 0) {
            return;
        }
        Point now = e.getLocationOnScreen();
        int dx = now.x - dragStart.x;
        int dy = now.y - dragStart.y;

        int x = startBounds.x;
        int y = startBounds.y;
        int w = startBounds.width;
        int h = startBounds.height;

        if ((zone & WEST) != 0) {
            int newW = w - dx;
            if (newW >= minW) { x += dx; w = newW; }
            else { x += (w - minW); w = minW; }
        }
        if ((zone & EAST) != 0) {
            w = Math.max(minW, w + dx);
        }
        if ((zone & NORTH) != 0) {
            int newH = h - dy;
            if (newH >= minH) { y += dy; h = newH; }
            else { y += (h - minH); h = minH; }
        }
        if ((zone & SOUTH) != 0) {
            h = Math.max(minH, h + dy);
        }

        frame.setBounds(x, y, w, h);
    }

    @Override
    public void mouseReleased(MouseEvent e) {
        dragStart = null;
        zone = 0;
    }

    @Override
    public void mouseExited(MouseEvent e) {
        if (dragStart == null) {
            frame.setCursor(Cursor.getDefaultCursor());
        }
    }

    private static final int NORTH = 1;
    private static final int SOUTH = 2;
    private static final int WEST = 4;
    private static final int EAST = 8;

    private int hitZone(Point p) {
        Dimension size = frame.getSize();
        int z = 0;
        if (p.y < BORDER) z |= NORTH;
        if (p.y > size.height - BORDER) z |= SOUTH;
        if (p.x < BORDER) z |= WEST;
        if (p.x > size.width - BORDER) z |= EAST;
        return z;
    }

    private static int cursorFor(int zone) {
        switch (zone) {
            case NORTH: return Cursor.N_RESIZE_CURSOR;
            case SOUTH: return Cursor.S_RESIZE_CURSOR;
            case WEST: return Cursor.W_RESIZE_CURSOR;
            case EAST: return Cursor.E_RESIZE_CURSOR;
            case NORTH | WEST: return Cursor.NW_RESIZE_CURSOR;
            case NORTH | EAST: return Cursor.NE_RESIZE_CURSOR;
            case SOUTH | WEST: return Cursor.SW_RESIZE_CURSOR;
            case SOUTH | EAST: return Cursor.SE_RESIZE_CURSOR;
            default: return Cursor.DEFAULT_CURSOR;
        }
    }
}
