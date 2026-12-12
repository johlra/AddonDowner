package com.addondowner;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.io.File;
import java.io.IOException;
import java.util.Date;

/**
 * Created by johlar on 12/03/15.
 *
 * Checks one addon for a new version and installs it into the WoW addon dir.
 */
public class UpdateWorker extends SwingWorker<String, Addon> {

	private final DefaultTableModel tblAddon;
	private final Addon addon;

	/**
	 * @param addon the instance from AddonDowner.allAddons, it gets the new version info
	 */
	public UpdateWorker(DefaultTableModel tblAddon, Addon addon) {
		this.tblAddon = tblAddon;
		this.addon = addon;
	}

	@Override
	protected String doInBackground() {
		Date start = new Date();
		setProgress(0);
		System.out.println("Doing " + addon.getName() + " from " + addon.getUrl());
		setProgress(1);
		setStatus("Checking");

		try {
			if (addon.isCurseForge()) {
				updateFromCurseForge();
			} else if (GitHub.parseRepo(addon.getUrl()) != null) {
				updateFromGitHub(GitHub.parseRepo(addon.getUrl()));
			} else if (WoWInterface.parseId(addon.getUrl()) > 0) {
				updateFromWoWInterface(WoWInterface.parseId(addon.getUrl()));
			} else if (Tukui.parseSlug(addon.getUrl()) != null) {
				updateFromTukui(Tukui.parseSlug(addon.getUrl()));
			} else if (CurseForge.slugFromUrl(addon.getUrl()) != null) {
				setStatus("Needs Project ID, add it again");
			} else {
				updateLegacy();
			}
		} catch (IOException e) {
			System.out.println("Error: " + e.getMessage());
			e.printStackTrace();
			setStatus("Error: " + e.getMessage());
		} catch (RuntimeException e) {
			e.printStackTrace();
			setStatus("Error: " + e);
		}
		System.out.println("Check/Update of " + addon.getName() + " took " + (new Date().getTime() - start.getTime()) + " ms");
		setProgress(100);
		return "Done";
	}

	private void updateFromCurseForge() throws IOException {
		CurseForge curseForge = new CurseForge(Preference.CURSEFORGE_API_KEY());
		CurseForge.Mod mod = curseForge.getMod(addon.getProjectId());
		setProgress(10);
		CurseForge.ModFile file = curseForge.findLatestFile(mod, Preference.WOW_VERSION_TYPE_ID());
		setProgress(20);

		if (file == null) {
			setStatus("No file for " + Preference.WOW_VERSION_NAME());
			return;
		}
		if (file.getId() == addon.getFileId() && !addon.getVersionDownloadPage().isEmpty()) {
			setStatus("Up to date (" + addon.getVersion() + ")");
			return;
		}
		if (!file.isDownloadable()) {
			setStatus("Manual download: " + file.getDisplayName());
			return;
		}

		setStatus("Downloading " + file.getDisplayName());
		File zip = curseForge.download(file, new File(AddonDowner.TEMP_FILE_DIR));
		setProgress(50);
		install(zip, file.getId(), file.getDownloadUrl(), file.getDisplayName());
	}

	private void updateFromGitHub(String[] repo) throws IOException {
		GitHub gitHub = new GitHub(Preference.GITHUB_TOKEN());
		GitHub.Match match = gitHub.findLatest(repo, Preference.WOW_VERSION_TYPE_ID());
		setProgress(20);

		if (match == null) {
			setStatus("No file for " + Preference.WOW_VERSION_NAME());
			return;
		}
		GitHub.Asset asset = match.getAsset();
		if (asset.getId() == addon.getFileId() && !addon.getVersionDownloadPage().isEmpty()) {
			setStatus("Up to date (" + addon.getVersion() + ")");
			return;
		}

		setStatus("Downloading " + asset.getName());
		File zip = gitHub.download(asset, new File(AddonDowner.TEMP_FILE_DIR));
		setProgress(50);
		install(zip, asset.getId(), asset.getDownloadUrl(), match.getRelease().getTagName());
	}

	private void updateFromWoWInterface(int addonId) throws IOException {
		WoWInterface wowInterface = new WoWInterface();
		WoWInterface.FileDetails file = wowInterface.getDetails(addonId);
		setProgress(20);

		// a new upload gets a new date
		if (file.getDate() == addon.getFileId() && !addon.getVersionDownloadPage().isEmpty()) {
			setStatus("Up to date (" + addon.getVersion() + ")");
			return;
		}

		setStatus("Downloading " + file.getName() + " " + file.getVersion());
		File zip = wowInterface.download(file, new File(AddonDowner.TEMP_FILE_DIR));
		setProgress(50);
		install(zip, file.getDate(), file.getDownloadUrl(), file.getVersion());
	}

	private void updateFromTukui(String slug) throws IOException {
		Tukui tukui = new Tukui();
		Tukui.AddonInfo info = tukui.getAddon(slug);
		setProgress(20);

		if (!info.supports(Preference.WOW_VERSION_TYPE_ID())) {
			setStatus("No file for " + Preference.WOW_VERSION_NAME());
			return;
		}
		if (info.getReleaseId() == addon.getFileId() && !addon.getVersionDownloadPage().isEmpty()) {
			setStatus("Up to date (" + addon.getVersion() + ")");
			return;
		}

		setStatus("Downloading " + info.getName() + " " + info.getVersion());
		File zip = tukui.download(info, new File(AddonDowner.TEMP_FILE_DIR));
		setProgress(50);
		// the download link has a one time token, remember the page instead
		install(zip, info.getReleaseId(), info.getWebUrl(), info.getVersion());
	}

	/**
	 * Unzips into the WoW addon dir and remembers what is installed.
	 *
	 * @param fallbackVersion shown if the toc files have no version
	 */
	private void install(File zip, long fileId, String downloadUrl, String fallbackVersion) throws IOException {
		setStatus("Extracting");
		ZipHandler zipHandler = new ZipHandler(zip.getPath(), Preference.WOW_ADDON_DIR());
		zipHandler.unzip();
		String version = zipHandler.getUniqueVersion();
		if (version == null || version.isEmpty()) {
			version = fallbackVersion;
		}
		setProgress(96);

		synchronized (AddonDowner.allAddons) {
			addon.setFileId(fileId);
			addon.setVersionDownloadPage(downloadUrl);
			addon.setVersion(version);
		}
		setStatus("Updated to " + version);
	}

	/**
	 * The pre 2020 way for non CurseForge urls.
	 */
	private void updateLegacy() throws IOException {
		String fileUrl = NetHandler.getDataHrefFromUrl(addon.getUrl());
		setProgress(10);
		System.out.println("File from " + fileUrl);
		if (fileUrl == null || fileUrl.isEmpty()) {
			setStatus("Error: no download link found");
			return;
		}

		if (fileUrl.equalsIgnoreCase(addon.getVersionDownloadPage())) {
			setStatus("Up to date");
			return;
		}

		setStatus("Downloading");
		String fileName = NetHandler.fileDownloader(fileUrl);
		setProgress(50);

		setStatus("Extracting");
		ZipHandler zipHandler = new ZipHandler(AddonDowner.TEMP_FILE_DIR + fileName, Preference.WOW_ADDON_DIR());
		zipHandler.unzip();
		String version = zipHandler.getUniqueVersion();
		setProgress(96);
		synchronized (AddonDowner.allAddons) {
			addon.setVersionDownloadPage(fileUrl);
			addon.setVersion(version);
		}
		setStatus("Updated");
	}

	/** Sets the status column of this addon's row, on the Swing thread. */
	private void setStatus(final String status) {
		SwingUtilities.invokeLater(new Runnable() {
			@Override
			public void run() {
				for (int row = 0; row < tblAddon.getRowCount(); row++) {
					String name = (String) tblAddon.getValueAt(row, 2);
					String url = (String) tblAddon.getValueAt(row, 3);
					if (addon.getName().equalsIgnoreCase(name) && addon.getUrl().equalsIgnoreCase(url)) {
						tblAddon.setValueAt(status, row, 0);
						return;
					}
				}
			}
		});
	}
}
