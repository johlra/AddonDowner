package com.addondowner;

import com.google.gson.Gson;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Client for the official CurseForge Core API (https://docs.curseforge.com/rest-api/).
 * The curseforge.com website blocks scripted access, so everything goes through the API with an API key.
 * The key we use is not allowed to search, so an addon is identified by its numeric "Project ID".
 */
public class CurseForge {

	private static final String API = "https://api.curseforge.com/v1/";
	private static final int HASH_ALGO_SHA1 = 1;

	public static class FileHash {
		String value;
		int algo;
	}

	public static class ModFile {
		long id;
		String displayName;
		String fileName;
		String downloadUrl;
		int releaseType;
		long fileLength;
		List<FileHash> hashes;
		List<String> gameVersions;

		public long getId() { return id; }
		public String getDisplayName() { return displayName; }
		public String getFileName() { return fileName; }
		public String getDownloadUrl() { return downloadUrl; }
		public int getReleaseType() { return releaseType; }
		public boolean isDownloadable() { return downloadUrl != null && !downloadUrl.isEmpty(); }

		public String getSha1() {
			if (hashes != null) {
				for (FileHash hash : hashes) {
					if (hash.algo == HASH_ALGO_SHA1) {
						return hash.value;
					}
				}
			}
			return null;
		}

		public String getReleaseTypeName() {
			switch (releaseType) {
				case 1: return "release";
				case 2: return "beta";
				case 3: return "alpha";
				default: return "unknown";
			}
		}
	}

	public static class FileIndex {
		String gameVersion;
		long fileId;
		String filename;
		int releaseType;
		Integer gameVersionTypeId;
	}

	public static class Links {
		String websiteUrl;
	}

	public static class Mod {
		int id;
		int gameId;
		String name;
		String slug;
		Links links;
		Boolean allowModDistribution;
		List<ModFile> latestFiles;
		List<FileIndex> latestFilesIndexes;

		public int getId() { return id; }
		public int getGameId() { return gameId; }
		public String getName() { return name; }
		public String getSlug() { return slug; }

		public String getWebsiteUrl() {
			if (links != null && links.websiteUrl != null) {
				return links.websiteUrl;
			}
			return "https://www.curseforge.com/wow/addons/" + slug;
		}
	}

	public static class VersionType {
		int id;
		String name;
		String slug;

		public VersionType(int id, String name) {
			this.id = id;
			this.name = name;
		}

		public int getId() { return id; }
		public String getName() { return name; }

		@Override
		public String toString() { return name; }
	}

	private static class ModResponse { Mod data; }
	private static class FileResponse { ModFile data; }
	private static class FilesResponse { List<ModFile> data; }
	private static class VersionTypesResponse { List<VersionType> data; }

	private final String apiKey;
	private final Gson gson = new Gson();

	public CurseForge(String apiKey) {
		this.apiKey = apiKey;
	}

	public Mod getMod(int projectId) throws IOException {
		ModResponse response = gson.fromJson(get("mods/" + projectId), ModResponse.class);
		if (response == null || response.data == null) {
			throw new IOException("CurseForge returned no data for project " + projectId);
		}
		if (response.data.gameId != AddonDowner.WOW_GAME_ID) {
			throw new IOException("Project " + projectId + " (" + response.data.name + ") is not a World of Warcraft addon");
		}
		return response.data;
	}

	public ModFile getFile(int projectId, long fileId) throws IOException {
		FileResponse response = gson.fromJson(get("mods/" + projectId + "/files/" + fileId), FileResponse.class);
		if (response == null || response.data == null) {
			throw new IOException("CurseForge returned no data for file " + fileId);
		}
		return response.data;
	}

	public List<VersionType> getWowVersionTypes() throws IOException {
		VersionTypesResponse response = gson.fromJson(get("games/" + AddonDowner.WOW_GAME_ID + "/version-types"), VersionTypesResponse.class);
		List<VersionType> ret = new ArrayList<VersionType>();
		if (response != null && response.data != null) {
			ret.addAll(response.data);
		}
		return ret;
	}

	/**
	 * Finds the newest file for the given WoW flavor (gameVersionTypeId).
	 * Prefers releases, then betas, then alphas.
	 *
	 * @return the file or null if the addon has no file for this flavor
	 */
	public ModFile findLatestFile(Mod mod, int gameVersionTypeId) throws IOException {
		FileIndex best = null;
		if (mod.latestFilesIndexes != null) {
			for (FileIndex index : mod.latestFilesIndexes) {
				if (index.gameVersionTypeId == null || index.gameVersionTypeId != gameVersionTypeId) {
					continue;
				}
				if (best == null
						|| index.releaseType < best.releaseType
						|| (index.releaseType == best.releaseType && index.fileId > best.fileId)) {
					best = index;
				}
			}
		}

		if (best == null) {
			// latestFilesIndexes don't always cover every flavor, ask for the file list instead
			FilesResponse response = gson.fromJson(get("mods/" + mod.id + "/files?gameVersionTypeId=" + gameVersionTypeId + "&pageSize=50"), FilesResponse.class);
			ModFile bestFile = null;
			if (response != null && response.data != null) {
				for (ModFile file : response.data) {
					if (bestFile == null
							|| file.releaseType < bestFile.releaseType
							|| (file.releaseType == bestFile.releaseType && file.id > bestFile.id)) {
						bestFile = file;
					}
				}
			}
			return bestFile;
		}

		if (mod.latestFiles != null) {
			for (ModFile file : mod.latestFiles) {
				if (file.id == best.fileId) {
					return file;
				}
			}
		}
		return getFile(mod.id, best.fileId);
	}

	/**
	 * Downloads the file into dir and verifies its SHA-1 against what the API reported.
	 */
	public File download(ModFile file, File dir) throws IOException {
		if (!file.isDownloadable()) {
			throw new IOException("The author of this addon does not allow downloads outside the CurseForge app");
		}
		File target = new File(dir, file.id + "-" + Http.safeFileName(file.fileName));
		return Http.download(file.downloadUrl, target, "SHA-1", file.getSha1());
	}

	private String get(String path) throws IOException {
		if (apiKey == null || apiKey.trim().isEmpty()) {
			throw new IOException("No CurseForge API key configured");
		}
		Map<String, String> headers = new LinkedHashMap<String, String>();
		headers.put("Accept", "application/json");
		headers.put("x-api-key", apiKey.trim());
		try {
			return Http.get(API + path, headers);
		} catch (Http.HttpStatusException e) {
			if (e.getStatus() == 403) {
				throw new IOException("CurseForge rejected the API key (HTTP 403) for " + path);
			}
			if (e.getStatus() == 404) {
				throw new IOException("Not found on CurseForge: " + path);
			}
			throw new IOException("CurseForge API error HTTP " + e.getStatus() + " for " + path);
		}
	}

	private static final Pattern PROJECTS_URL = Pattern.compile("/projects/(\\d+)");
	private static final Pattern SLUG_URL = Pattern.compile("(?:/wow/addons/|/addons/wow/)([A-Za-z0-9_-]+)");

	/**
	 * Accepts "1714201", " 1714201 " or "https://www.curseforge.com/projects/1714201".
	 *
	 * @return project id or 0 if none found
	 */
	public static int parseProjectId(String text) {
		if (text == null) {
			return 0;
		}
		String trimmed = text.trim();
		if (trimmed.matches("\\d{1,9}")) {
			return Integer.parseInt(trimmed);
		}
		Matcher matcher = PROJECTS_URL.matcher(trimmed);
		if (matcher.find()) {
			return Integer.parseInt(matcher.group(1));
		}
		return 0;
	}

	/**
	 * Gets the addon slug from both new (curseforge.com/wow/addons/slug) and old (curse.com/addons/wow/slug/download) urls.
	 *
	 * @return slug or null if not a CurseForge addon url
	 */
	public static String slugFromUrl(String url) {
		if (url == null || !(url.contains("curseforge.com") || url.contains("curse.com"))) {
			return null;
		}
		Matcher matcher = SLUG_URL.matcher(url);
		if (matcher.find()) {
			return matcher.group(1).toLowerCase();
		}
		return null;
	}
}
