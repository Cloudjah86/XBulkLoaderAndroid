package de.cloudjah86.xbulkloader.model;

/** Ein X-Account. */
public final class XUser {

    public final String id;
    public final String username;
    public final String name;
    public final String profileImageUrl;
    public final long followers;

    public XUser(String id, String username, String name, String profileImageUrl, long followers) {
        this.id = id;
        this.username = username;
        this.name = name;
        this.profileImageUrl = profileImageUrl;
        this.followers = followers;
    }

    /** URL des Accounts. */
    public String profileUrl() {
        return "https://x.com/" + username;
    }

    @Override
    public String toString() {
        return username + " (" + name + ")";
    }
}
