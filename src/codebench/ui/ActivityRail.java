package codebench.ui;

import codebench.i18n.Texts;

import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.event.ActionListener;

/**
 * Narrow icon rail on the left edge — the defining element of the IDE chrome.
 * 48 px wide, darkest surface, with icon buttons that toggle left-panel content.
 */
public final class ActivityRail extends JPanel {

    private final RailButton explorer = new RailButton(RailButton.Glyph.FOLDER, Texts.get("panel.tests"));
    private final RailButton search = new RailButton(RailButton.Glyph.SEARCH, Texts.get("tooltip.find"));
    private final RailButton git = new RailButton(RailButton.Glyph.BRANCH, Texts.get("panel.versions"));
    private final RailButton extensions = new RailButton(RailButton.Glyph.GRID, Texts.get("rail.extensions"));
    private final RailButton settings = new RailButton(RailButton.Glyph.GEAR, Texts.get("action.settings"));

    public ActivityRail() {
        this(Texts.get("panel.tests"), true);
    }

    public ActivityRail(String explorerName, boolean showExtensions) {
        super(new BorderLayout());
        explorer.setToolTipText(explorerName);
        explorer.getAccessibleContext().setAccessibleName(explorerName);
        SideRail rail = new SideRail();
        rail.addTop(explorer);
        rail.addTop(search);
        rail.addTop(git);
        if (showExtensions) rail.addTop(extensions);
        rail.addBottom(settings);
        add(rail, BorderLayout.CENTER);
    }

    public void addExplorerListener(ActionListener l) {
        explorer.addActionListener(l);
    }

    public void addSearchListener(ActionListener l) {
        search.addActionListener(l);
    }

    public void addGitListener(ActionListener l) {
        git.addActionListener(l);
    }

    public void addExtensionsListener(ActionListener l) {
        extensions.addActionListener(l);
    }

    public void addSettingsListener(ActionListener l) {
        settings.addActionListener(l);
    }

    public void setExplorerActive(boolean active) {
        explorer.setActive(active);
    }

    public void setSearchActive(boolean active) {
        search.setActive(active);
    }

    public void setGitActive(boolean active) {
        git.setActive(active);
    }
}
