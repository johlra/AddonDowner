package com.addondowner;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Addons from WoWInterface, e.g. https://www.wowinterface.com/downloads/info5108-Clique.html
 *
 * Uses the public MMOUI API, no key needed. A WoWInterface addon has one file, usually with toc files
 * for every WoW version it supports, so there is no file to pick per WoW version.
 */
public class WoWInterface {

	private static final String API = "https://api.mmoui.com/v3/game/WOW/";

	public static class FileDetails {
		@SerializedName("UID")
		String id;
		@SerializedName("UIName")
		String name;
		@SerializedName("UIVersion")
		String version;
		/** Upload time in ms, changes with every new file. */
		@SerializedName("UIDate")
		long date;
		@SerializedName("UIMD5")
		String md5;
		@SerializedName("UIFileName")
		String fileName;
		@SerializedName("UIDownload")
		String downloadUrl;

		public String getName() { return name; }
		public String getVersion() { return version; }
		public long getDate() { return date; }
		public String getDownloadUrl() { return downloadUrl; }

		public String getDateText() {
			return new SimpleDateFormat("yyyy-MM-dd").format(new Date(date));
		}
	}

	private final Gson gson = new Gson();

	public FileDetails getDetails(int addonId) throws IOException {
		String json;
		try {
			json = Http.get(API + "filedetails/" + addonId + ".json", Collections.<String, String>emptyMap());
		} catch (Http.HttpStatusException e) {
			if (e.getStatus() == 404) {
				throw new IOException("Not found on WoWInterface: addon " + addonId);
			}
			throw new IOException("WoWInterface API error HTTP " + e.getStatus() + " for addon " + addonId);
		}
		FileDetails[] details = gson.fromJson(json, FileDetails[].class);
		if (details == null || details.length == 0 || details[0] == null) {
			throw new IOException("WoWInterface returned no data for addon " + addonId);
		}
		FileDetails file = details[0];
		if (file.downloadUrl == null || file.downloadUrl.isEmpty()) {
			throw new IOException("WoWInterface has no download for " + file.name);
		}
		return file;
	}

	/**
	 * Downloads the file into dir, verified with the MD5 WoWInterface reports.
	 */
	public File download(FileDetails file, File dir) throws IOException {
		String name = file.fileName == null || file.fileName.isEmpty() ? file.id + ".zip" : file.fileName;
		File target = new File(dir, "wowi" + file.id + "-" + file.date + "-" + Http.safeFileName(name));
		return Http.download(file.downloadUrl, target, "MD5", file.md5);
	}

	private static final Pattern INFO_URL = Pattern.compile("wowinterface\\.com/downloads/(?:info|download|fileinfo\\.php\\?(?:.*&)?id=)(\\d+)", Pattern.CASE_INSENSITIVE);

	/**
	 * Gets the addon id from urls like https://www.wowinterface.com/downloads/info5108-Clique.html,
	 * .../downloads/download5108-Clique or .../downloads/fileinfo.php?id=5108
	 *
	 * @return the id or 0 if not a WoWInterface addon url
	 */
	public static int parseId(String url) {
		if (url == null) {
			return 0;
		}
		Matcher matcher = INFO_URL.matcher(url);
		if (matcher.find()) {
			try {
				return Integer.parseInt(matcher.group(1));
			} catch (NumberFormatException e) {
				return 0;
			}
		}
		return 0;
	}

	public static String infoUrl(int addonId) {
		return "https://www.wowinterface.com/downloads/info" + addonId;
	}
}
