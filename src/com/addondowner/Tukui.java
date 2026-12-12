package com.addondowner;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ElvUI and Tukui from tukui.org, e.g. https://tukui.org/elvui
 *
 * Uses the public Tukui API, no key needed. One zip covers all WoW versions the addon supports,
 * "patch" in the API tells which those are. The download link has a new token on every call,
 * so versions are told apart by version + last_update instead.
 */
public class Tukui {

	private static final String API = "https://api.tukui.org/v1/";

	public static class AddonInfo {
		String slug;
		String name;
		String version;
		@SerializedName("url")
		String downloadUrl;
		@SerializedName("web_url")
		String webUrl;
		@SerializedName("last_update")
		String lastUpdate;
		List<String> patch;

		public String getSlug() { return slug; }
		public String getName() { return name; }
		public String getVersion() { return version; }
		public String getDownloadUrl() { return downloadUrl; }
		public String getLastUpdate() { return lastUpdate; }

		public String getWebUrl() {
			return webUrl == null || webUrl.isEmpty() ? "https://tukui.org/" + slug : webUrl;
		}

		/** Stands for this exact release, a new release gives a new id. */
		public long getReleaseId() {
			long id = ((long) (version + "|" + lastUpdate).hashCode()) & 0xffffffffL;
			return id == 0 ? 1 : id;
		}

		/**
		 * @param gameVersionTypeId CurseForge id of the chosen WoW version
		 * @return true if the addon lists a patch for it (or we can't tell)
		 */
		public boolean supports(int gameVersionTypeId) {
			String flavor = GitHub.flavorFor(gameVersionTypeId);
			if (flavor == null || patch == null || patch.isEmpty()) {
				return true;
			}
			for (String p : patch) {
				if (flavor.equals(flavorFromPatch(p))) {
					return true;
				}
			}
			return false;
		}
	}

	private final Gson gson = new Gson();

	public AddonInfo getAddon(String slug) throws IOException {
		String json;
		try {
			json = Http.get(API + "addon/" + slug, Collections.<String, String>emptyMap());
		} catch (Http.HttpStatusException e) {
			if (e.getStatus() == 404) {
				throw new IOException("Not found on Tukui: " + slug + " (only elvui and tukui are there)");
			}
			throw new IOException("Tukui API error HTTP " + e.getStatus() + " for " + slug);
		}
		AddonInfo info = gson.fromJson(json, AddonInfo.class);
		if (info == null || info.downloadUrl == null || info.downloadUrl.isEmpty()) {
			throw new IOException("Tukui returned no download for " + slug);
		}
		return info;
	}

	/**
	 * Downloads the zip into dir. Tukui gives no checksum, ZipHandler checks that it is a real addon zip.
	 */
	public File download(AddonInfo info, File dir) throws IOException {
		File target = new File(dir, "tukui-" + Http.safeFileName(info.slug + "-" + info.version) + ".zip");
		return Http.download(info.downloadUrl, target, null, null);
	}

	/**
	 * WoW version from a game patch number, the same names as the BigWigs packager uses.
	 * 1.15.x classic, 1.60.x WoW Forever, 2.5 TBC, 3.4 Wrath, 3.80 Titan, 4.4 Cata, 5.5 Mists, 6+ retail.
	 */
	static String flavorFromPatch(String patch) {
		String[] parts = patch.trim().split("\\.");
		try {
			int major = Integer.parseInt(parts[0]);
			int minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
			switch (major) {
				case 1: return minor >= 60 ? "forever" : "classic";
				case 2: return "bcc";
				case 3: return minor >= 80 ? "titan" : "wrath";
				case 4: return "cata";
				case 5: return "mists";
				default: return major >= 6 ? "mainline" : null;
			}
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static final Pattern TUKUI_URL = Pattern.compile("^(?:https?://)?(?:[a-z0-9-]+\\.)?tukui\\.org(/[^?#]*)?(\\?[^#]*)?", Pattern.CASE_INSENSITIVE);
	private static final Pattern UI_PARAM = Pattern.compile("[?&]ui=([A-Za-z0-9_-]+)");
	private static final Pattern API_PATH = Pattern.compile("^/v1/addon/([A-Za-z0-9_-]+)");
	private static final Pattern SLUG_PATH = Pattern.compile("^/([A-Za-z0-9_-]+)/?$");

	/**
	 * Gets the addon slug from urls like https://tukui.org/elvui, https://www.tukui.org/download.php?ui=elvui,
	 * https://api.tukui.org/v1/addon/elvui and the old http://www.tukui.org/dl.php (ElvUI).
	 *
	 * @return slug or null if not a Tukui addon url
	 */
	public static String parseSlug(String url) {
		if (url == null) {
			return null;
		}
		Matcher matcher = TUKUI_URL.matcher(url.trim());
		if (!matcher.find()) {
			return null;
		}
		String path = matcher.group(1) == null ? "" : matcher.group(1);
		String query = matcher.group(2) == null ? "" : matcher.group(2);

		Matcher ui = UI_PARAM.matcher(query);
		if (ui.find()) {
			return ui.group(1).toLowerCase();
		}
		if (path.equalsIgnoreCase("/dl.php")) {
			return "elvui";
		}
		Matcher api = API_PATH.matcher(path);
		if (api.find()) {
			return api.group(1).toLowerCase();
		}
		Matcher slug = SLUG_PATH.matcher(path);
		if (slug.find()) {
			return slug.group(1).toLowerCase();
		}
		return null;
	}
}
