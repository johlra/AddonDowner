package com.addondowner;

import com.google.gson.Gson;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Client for the official CurseForge Core API (https://docs.curseforge.com/rest-api/).
 * The curseforge.com website blocks scripted access, so everything goes through the API with an API key.
 * The key we use is not allowed to search, so an addon is identified by its numeric "Project ID".
 */
public class CurseForge {

	private static final String API = "https://api.curseforge.com/v1/";
	private static final String USER_AGENT = "AddonDowner";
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
		if (!dir.exists() && !dir.mkdirs()) {
			throw new IOException("Could not create " + dir);
		}
		String safeName = new File(file.fileName).getName();
		File target = new File(dir, file.id + "-" + safeName);
		String expectedSha1 = file.getSha1();

		if (target.exists() && expectedSha1 != null && expectedSha1.equalsIgnoreCase(sha1(target))) {
			System.out.println("Have cached " + target);
			return target;
		}

		File tmp = new File(dir, target.getName() + ".part");
		HttpURLConnection connection = open(file.downloadUrl, false);
		try {
			int status = connection.getResponseCode();
			if (status != 200) {
				throw new IOException("Download failed, HTTP " + status + " from " + file.downloadUrl);
			}
			try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
				byte[] buffer = new byte[64 * 1024];
				int read;
				while ((read = in.read(buffer)) != -1) {
					out.write(buffer, 0, read);
				}
			}
		} finally {
			connection.disconnect();
		}

		if (expectedSha1 != null) {
			String actual = sha1(tmp);
			if (!expectedSha1.equalsIgnoreCase(actual)) {
				tmp.delete();
				throw new IOException("Downloaded file is corrupt (SHA-1 " + actual + ", expected " + expectedSha1 + ")");
			}
		}
		if (target.exists()) {
			target.delete();
		}
		if (!tmp.renameTo(target)) {
			throw new IOException("Could not rename " + tmp + " to " + target);
		}
		System.out.println("Downloaded " + target);
		return target;
	}

	private String get(String path) throws IOException {
		if (apiKey == null || apiKey.trim().isEmpty()) {
			throw new IOException("No CurseForge API key configured");
		}
		HttpURLConnection connection = open(API + path, true);
		try {
			int status = connection.getResponseCode();
			if (status == 403) {
				throw new IOException("CurseForge rejected the API key (HTTP 403) for " + path);
			}
			if (status == 404) {
				throw new IOException("Not found on CurseForge: " + path);
			}
			if (status != 200) {
				throw new IOException("CurseForge API error HTTP " + status + " for " + path);
			}
			try (InputStream in = connection.getInputStream()) {
				return readAll(in);
			}
		} finally {
			connection.disconnect();
		}
	}

	private HttpURLConnection open(String url, boolean api) throws IOException {
		HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
		connection.setConnectTimeout(AddonDowner.HTTP_TIMEOUT);
		connection.setReadTimeout(AddonDowner.HTTP_TIMEOUT);
		connection.setInstanceFollowRedirects(true);
		connection.setRequestProperty("User-Agent", USER_AGENT);
		if (api) {
			connection.setRequestProperty("Accept", "application/json");
			connection.setRequestProperty("x-api-key", apiKey.trim());
		}
		return connection;
	}

	private static String readAll(InputStream in) throws IOException {
		Reader reader = new InputStreamReader(in, "UTF-8");
		StringBuilder sb = new StringBuilder();
		char[] buffer = new char[8192];
		int read;
		while ((read = reader.read(buffer)) != -1) {
			sb.append(buffer, 0, read);
		}
		return sb.toString();
	}

	static String sha1(File file) throws IOException {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-1");
			try (InputStream in = new FileInputStream(file)) {
				byte[] buffer = new byte[64 * 1024];
				int read;
				while ((read = in.read(buffer)) != -1) {
					digest.update(buffer, 0, read);
				}
			}
			StringBuilder sb = new StringBuilder();
			for (byte b : digest.digest()) {
				sb.append(String.format("%02x", b));
			}
			return sb.toString();
		} catch (NoSuchAlgorithmException e) {
			throw new IOException(e);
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
