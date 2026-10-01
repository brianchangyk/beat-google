package tw.edu.nccu.beatgoogle.model;

import java.util.Objects;

/** A site as a tree of pages. Traversals (scoring, printing) are added in Stage 2. */
public class WebTree {

    private final WebNode root;

    /** Creates a tree with the site's start page as its root. */
    public WebTree(WebNode root) {
        this.root = Objects.requireNonNull(root, "root");
    }

    public WebNode getRoot() {
        return root;
    }
}
