package com.addondowner;

import javax.swing.*;
import java.io.IOException;
import java.util.List;

/**
 * Created by johlar on 12/03/15.
 *
 * Adds an addon to the list. CurseForge addons are looked up through the API with their Project ID,
 * the actual download is done by UpdateWorker afterwards.
 * Progress reaches 100 only when the addon was added, so the dialog can stay open to show errors.
 */
public class FetchNewAddonWorker extends SwingWorker<String, Addon> {

	private final String url;
	private final int projectId;
	private final JTextPane helpTextPane;
	private volatile String progress = "";

	public FetchNewAddonWorker(String url, int projectId, JTextPane helpTextPane) {
		this.url = url == null ? "" : url.trim();
		this.projectId = projectId;
		this.helpTextPane = helpTextPane;
	}

	public String getProgressText() {
		return progress;
	}

	@Override
	protected String doInBackground() throws Exception {
		try {
			int pid = projectId > 0 ? projectId : CurseForge.parseProjectId(url);
			if (pid > 0) {
				addCurseForgeAddon(pid);
			} else if (GitHub.parseRepo(url) != null) {
				addGitHubAddon(GitHub.parseRepo(url));
			} else if (WoWInterface.parseId(url) > 0) {
				addWoWInterfaceAddon(WoWInterface.parseId(url));
			} else if (Tukui.parseSlug(url) != null) {
				addTukuiAddon(Tukui.parseSlug(url));
			} else if (CurseForge.slugFromUrl(url) != null) {
				updateStatus("A CurseForge addon needs its Project ID.\n"
						+ "Open the addon page, find \"Project ID\" in the About Project box and enter it.", 1);
				return "Failed";
			} else if (url.isEmpty()) {
				updateStatus("Enter a CurseForge Project ID, or a GitHub, WoWInterface or Tukui URL", 1);
				return "Failed";
			} else {
				addLegacyAddon();
			}
		} catch (IOException e1) {
			e1.printStackTrace();
			updateStatus("Error adding addon:\n" + e1.getMessage(), 1);
			return "Failed";
		}
		updateStatus("Done", 100);
		return "Done";
	}

	private void addCurseForgeAddon(int pid) throws IOException {
		CurseForge curseForge = new CurseForge(Preference.CURSEFORGE_API_KEY());
		updateStatus("Looking up CurseForge project " + pid, 10);
		CurseForge.Mod mod = curseForge.getMod(pid);
		updateStatus("Found: " + mod.getName() + " (" + mod.getWebsiteUrl() + ")", 40);

		int flavor = Preference.WOW_VERSION_TYPE_ID();
		CurseForge.ModFile file = curseForge.findLatestFile(mod, flavor);
		if (file == null) {
			updateStatus("Warning: no file for " + Preference.WOW_VERSION_NAME() + " yet, adding it anyway", 60);
		} else {
			updateStatus("Latest for " + Preference.WOW_VERSION_NAME() + ": " + file.getDisplayName() + " (" + file.getReleaseTypeName() + ")", 60);
			if (!file.isDownloadable()) {
				updateStatus("Warning: the author does not allow downloads outside the CurseForge app,\n"
						+ "you will have to download this addon by hand", 60);
			}
		}

		String slug = mod.getSlug() == null ? null : mod.getSlug().toLowerCase();
		synchronized (AddonDowner.allAddons) {
			for (Addon addon : AddonDowner.allAddons) {
				if (addon.getProjectId() == pid) {
					updateStatus(addon.getName() + " is already in the list", 90);
					return;
				}
			}
			// An addon from the old (pre API) days, give it the project id instead of adding a duplicate
			for (Addon addon : AddonDowner.allAddons) {
				// only old curse.com/curseforge.com entries, never addons from other sources
				if (addon.getProjectId() == 0
						&& CurseForge.slugFromUrl(addon.getUrl()) != null
						&& ((slug != null && slug.equals(CurseForge.slugFromUrl(addon.getUrl())))
						|| mod.getName().equalsIgnoreCase(addon.getName()))) {
					addon.setProjectId(pid);
					addon.setName(mod.getName());
					addon.setUrl(mod.getWebsiteUrl());
					addon.setVersionDownloadPage("");
					addon.setFileId(0);
					updateStatus("Updated existing " + addon.getName() + " with the Project ID", 90);
					return;
				}
			}
			// names must be unique, the table finds addons by name
			String name = Addon.findByName(mod.getName()) == null ? mod.getName() : mod.getName() + " (CurseForge)";
			Addon addon = new Addon(0, name, mod.getWebsiteUrl());
			addon.setProjectId(pid);
			AddonDowner.allAddons.add(addon);
		}
		updateStatus("Added " + mod.getName() + " from CurseForge", 90);
	}

	private void addGitHubAddon(String[] repo) throws IOException {
		String repoUrl = GitHub.repoUrl(repo);
		synchronized (AddonDowner.allAddons) {
			for (Addon addon : AddonDowner.allAddons) {
				if (GitHub.sameRepo(addon.getUrl(), repoUrl)) {
					updateStatus(addon.getName() + " is already in the list", 90);
					return;
				}
			}
		}

		updateStatus("Looking at the releases of " + repoUrl, 10);
		GitHub.Match match = new GitHub(Preference.GITHUB_TOKEN()).findLatest(repo, Preference.WOW_VERSION_TYPE_ID());
		String name = repo[1];
		if (match == null) {
			updateStatus("Warning: no file for " + Preference.WOW_VERSION_NAME() + " in the newest releases, adding it anyway", 60);
		} else {
			if (match.getName() != null && !match.getName().trim().isEmpty()) {
				name = match.getName().trim();
			}
			updateStatus("Latest for " + Preference.WOW_VERSION_NAME() + ": " + match.getAsset().getName()
					+ (match.getRelease().isPrerelease() ? " (pre-release)" : ""), 60);
		}

		synchronized (AddonDowner.allAddons) {
			for (Addon addon : AddonDowner.allAddons) {
				if (GitHub.sameRepo(addon.getUrl(), repoUrl)) {
					updateStatus(addon.getName() + " is already in the list", 90);
					return;
				}
			}
			if (Addon.findByName(name) != null) {
				name = name + " (" + repo[0] + ")";
			}
			AddonDowner.allAddons.add(new Addon(0, name, repoUrl));
		}
		updateStatus("Added " + name, 90);
	}

	private void addWoWInterfaceAddon(int addonId) throws IOException {
		String infoUrl = WoWInterface.infoUrl(addonId);
		synchronized (AddonDowner.allAddons) {
			for (Addon addon : AddonDowner.allAddons) {
				if (WoWInterface.parseId(addon.getUrl()) == addonId) {
					updateStatus(addon.getName() + " is already in the list", 90);
					return;
				}
			}
		}

		updateStatus("Looking up WoWInterface addon " + addonId, 10);
		WoWInterface.FileDetails file = new WoWInterface().getDetails(addonId);
		updateStatus("Found: " + file.getName() + " " + file.getVersion() + ", uploaded " + file.getDateText(), 60);

		String name;
		synchronized (AddonDowner.allAddons) {
			for (Addon addon : AddonDowner.allAddons) {
				if (WoWInterface.parseId(addon.getUrl()) == addonId) {
					updateStatus(addon.getName() + " is already in the list", 90);
					return;
				}
			}
			name = Addon.findByName(file.getName()) == null ? file.getName() : file.getName() + " (WoWInterface)";
			AddonDowner.allAddons.add(new Addon(0, name, infoUrl));
		}
		updateStatus("Added " + name + " from WoWInterface", 90);
	}

	private void addTukuiAddon(String slug) throws IOException {
		updateStatus("Looking up " + slug + " on Tukui", 10);
		Tukui.AddonInfo info = new Tukui().getAddon(slug);
		updateStatus("Found: " + info.getName() + " " + info.getVersion() + ", updated " + info.getLastUpdate(), 60);
		if (!info.supports(Preference.WOW_VERSION_TYPE_ID())) {
			updateStatus("Warning: " + info.getName() + " does not support " + Preference.WOW_VERSION_NAME() + " yet, adding it anyway", 60);
		}

		String name;
		synchronized (AddonDowner.allAddons) {
			for (Addon addon : AddonDowner.allAddons) {
				if (info.getSlug().equalsIgnoreCase(Tukui.parseSlug(addon.getUrl()))) {
					updateStatus(addon.getName() + " is already in the list", 90);
					return;
				}
			}
			name = Addon.findByName(info.getName()) == null ? info.getName() : info.getName() + " (Tukui)";
			AddonDowner.allAddons.add(new Addon(0, name, info.getWebUrl()));
		}
		updateStatus("Added " + name + " from Tukui", 90);
	}

	/**
	 * The pre 2020 way for non CurseForge urls: scrape the page for a download link and read the name from the toc.
	 */
	private void addLegacyAddon() throws IOException {
		updateStatus("Not a CurseForge addon, trying the old way", 0);
		String fileUrl = NetHandler.getDataHrefFromUrl(url);
		if (fileUrl == null || fileUrl.isEmpty()) {
			throw new IOException("Found no download link on " + url);
		}
		updateStatus("Found file " + fileUrl, 40);
		String fileName = NetHandler.fileDownloader(fileUrl);
		updateStatus("Have " + fileName, 80);

		ZipHandler zipHandler = new ZipHandler(AddonDowner.TEMP_FILE_DIR + fileName);
		zipHandler.unzip();
		List<Toc> tocs = zipHandler.getTocs();
		String title = Toc.getUniqueTitle(tocs);
		if (title.isEmpty()) {
			title = fileName;
		}
		updateStatus("Found title: " + title, 85);
		synchronized (AddonDowner.allAddons) {
			AddonDowner.allAddons.add(new Addon(0, title, url));
		}
	}

	private void updateStatus(final String progressMessage, int progress) {
		this.progress += progressMessage + "\n";
		final String text = this.progress;
		SwingUtilities.invokeLater(new Runnable() {
			@Override
			public void run() {
				helpTextPane.setText(text);
			}
		});
		setProgress(progress);
	}
}
