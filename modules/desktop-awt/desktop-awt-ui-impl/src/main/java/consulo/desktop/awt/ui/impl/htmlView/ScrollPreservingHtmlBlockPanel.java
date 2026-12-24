package consulo.desktop.awt.ui.impl.htmlView;

import consulo.ui.ex.awt.event.MouseEventAdapter;
import org.cobraparser.html.HtmlRendererContext;
import org.cobraparser.html.domimpl.NodeImpl;
import org.cobraparser.html.gui.HtmlBlockPanel;
import org.cobraparser.html.renderer.BoundableRenderable;
import org.cobraparser.html.renderer.FrameContext;
import org.cobraparser.html.renderer.RBlock;
import org.cobraparser.html.renderer.RBlockViewport;
import org.cobraparser.ua.UserAgentContext;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseWheelEvent;

class ScrollPreservingHtmlBlockPanel extends HtmlBlockPanel {
    public ScrollPreservingHtmlBlockPanel(Color background,
                                          boolean opaque,
                                          UserAgentContext pcontext,
                                          HtmlRendererContext rcontext,
                                          FrameContext frameContext) {
        super(background, opaque, pcontext, rcontext, frameContext);
    }

    /**
     * Cobra takes every wheel event, even when nothing in the document moves - then the event goes to the parent, so a
     * scroll pane the view is in goes on scrolling under the mouse.
     */
    @Override
    protected void processMouseWheelEvent(MouseWheelEvent e) {
        Container parent = getParent();
        if (parent == null || canScroll(e)) {
            super.processMouseWheelEvent(e);
            return;
        }
        Point point = SwingUtilities.convertPoint(this, e.getPoint(), parent);
        parent.dispatchEvent(MouseEventAdapter.convert(e, parent, point.x, point.y));
    }

    /**
     * Whether a block under the mouse has room left in the direction of the wheel. The precise rotation is asked, as a
     * touchpad sends events of less than one whole step.
     */
    private boolean canScroll(MouseWheelEvent e) {
        int direction = (int) Math.signum(e.getPreciseWheelRotation());
        if (rblock == null || direction == 0) {
            return false;
        }
        BoundableRenderable renderable = rblock.getLowestRenderableSpot(e.getX(), e.getY()).renderable;
        while (renderable != null) {
            // Cobra does not tell the room left, only whether a scroll moved the block - so it is moved and put back
            if (renderable instanceof RBlock block && block.scrollBy(Adjustable.VERTICAL, direction)) {
                block.scrollBy(Adjustable.VERTICAL, -direction);
                return true;
            }
            renderable = renderable.getParent();
        }
        return false;
    }

    @Override
    public void setRootNode(NodeImpl node) {
        if (node != null) {
            int oldX = 32768;
            int oldY = 32768;
            if (rblock != null) {
                RBlockViewport viewport = rblock.getRBlockViewport();
                oldX = viewport.getX();
                oldY = viewport.getY();
            }
            RBlock block = new RBlock(node, 0, this.ucontext, this.rcontext,
                this.frameContext, this);
            // block.setDefaultPaddingInsets(this.defaultPaddingInsets);
            block.setDefaultOverflowX(this.defaultOverflowX);
            block.setDefaultOverflowY(this.defaultOverflowY);

            block.getRBlockViewport().setX(oldX);
            block.getRBlockViewport().setY(oldY);

            node.setUINode(block);
            this.rblock = block;
        }
        else {
            this.rblock = null;
        }
        this.invalidate();
        this.validateAll();
        this.repaint();
    }
}
