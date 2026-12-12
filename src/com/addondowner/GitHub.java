package com.addondowner;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Addons published as GitHub release assets, e.g. https://github.com/DeadlyBossMods/DeadlyBossMods
 *
 * Most addons are released with the BigWigs packager, which attaches a release.json telling which
 * zip is for which WoW flavor. Without it we guess from the zip names.
 * GitHub allows 60 API calls an hour without a token, set github_token in config.json for more.
 */
public class GitHub {

	private static final String API = "https://api.github.com/";
	/** How many of the newest releases to look through for a file for our flavor. */
	private static final int RELEASES_TO_CHECK = 10;

	public static class Asset {
		long id;
		String name;
		long size;
		String state;
		String digest;
		@SerializedName("browser_download_url")
		String downloadUrl;

		public long getId() { return id; }
		public String getName() { return name; }
		public String getDownloadUrl() { return downloadUrl; }
	}

	public static class Release {
		long id;
		@SerializedName("tag_name")
		String tagName;
		String name;
		boolean draft;
		boolean prerelease;
		List<Asset> assets;

		public String getTagName() { return tagName; }
		public boolean isPrerelease() { return prerelease; }
	}

	/** release.json from the BigWigs packager. */
	static class PackagerFile {
		List<PackagerRelease> releases;
	}

	static class PackagerRelease {
		String name;
		String version;
		String filename;
		boolean nolib;
		List<PackagerMetadata> metadata;
	}

	static class PackagerMetadata {
		String flavor;
		@SerializedName("interface")
		int interfaceVersion;
	}

	/** The file to install. */
	public static class Match {
		final Release release;
		final Asset asset;
		/** Addon name from release.json, null if there was none. */
		final String name;

		Match(Release release, Asset asset, String name) {
			this.release = release;
			this.asset = asset;
			this.name = name;
		}

		public Release getRelease() { return release; }
		public Asset getAsset() { return asset; }
		public String getName() { return name; }
	}

	private final String token;
	private final Gson gson = new Gson();

	/**
	 * @param token GitHub token, may be empty
	 */
	public GitHub(String token) {
		this.token = token == null ? "" : token.trim();
	}

	/**
	 * Finds the newest release with a zip for the WoW flavor (CurseForge gameVersionTypeId).
	 * Prefers full releases, takes a pre-release only if there is no full release for the flavor.
	 *
	 * @return the match or null if none of the newest releases has a file for the flavor
	 */
	public Match findLatest(String[] repo, int gameVersionTypeId) throws IOException {
		Release[] releases = getReleases(repo);
		if (releases.length == 0) {
			throw new IOException(repo[0] + "/" + repo[1] + " has no releases on GitHub");
		}
		String flavor = flavorFor(gameVersionTypeId);
		Match preRelease = null;
		boolean anyZip = false;
		for (Release release : releases) {
			if (release.draft || release.assets == null) {
				continue;
			}
			if (release.prerelease && preRelease != null) {
				continue;
			}
			if (!zips(release).isEmpty()) {
				anyZip = true;
			}
			Match match = findAsset(release, flavor);
			if (match != null) {
				if (!release.prerelease) {
					return match;
				}
				preRelease = match;
			}
		}
		if (preRelease == null && !anyZip) {
			throw new IOException("The GitHub releases of " + repo[0] + "/" + repo[1] + " have no zip files to download");
		}
		return preRelease;
	}

	/**
	 * Downloads the asset into dir, verified with GitHub's SHA-256 digest when there is one.
	 */
	public File download(Asset asset, File dir) throws IOException {
		File target = new File(dir, "gh" + asset.id + "-" + Http.safeFileName(asset.name));
		String algo = null;
		String expected = null;
		if (asset.digest != null && asset.digest.startsWith("sha256:")) {
			algo = "SHA-256";
			expected = asset.digest.substring("sha256:".length());
		}
		return Http.download(asset.downloadUrl, target, algo, expected);
	}

	private Release[] getReleases(String[] repo) throws IOException {
		Map<String, String> headers = new LinkedHashMap<String, String>();
		headers.put("Accept", "application/vnd.github+json");
		headers.put("X-GitHub-Api-Version", "2022-11-28");
		if (!token.isEmpty()) {
			headers.put("Authorization", "Bearer " + token);
		}
		String path = "repos/" + repo[0] + "/" + repo[1] + "/releases?per_page=" + RELEASES_TO_CHECK;
		try {
			Release[] releases = gson.fromJson(Http.get(API + path, headers), Release[].class);
			return releases == null ? new Release[0] : releases;
		} catch (Http.HttpStatusException e) {
			if ((e.getStatus() == 403 || e.getStatus() == 429) && "0".equals(e.getRateLimitRemaining())) {
				String when = "";
				try {
					long reset = Long.parseLong(e.getRateLimitReset()) * 1000;
					when = " until " + new SimpleDateFormat("HH:mm").format(new Date(reset));
				} catch (NumberFormatException ignored) {
					// no reset time
				}
				throw new IOException("GitHub limit reached, wait" + when + " or set github_token in config.json");
			}
			if (e.getStatus() == 401) {
				throw new IOException("GitHub rejected github_token in config.json (HTTP 401)");
			}
			if (e.getStatus() == 404) {
				throw new IOException("Not found on GitHub: " + repo[0] + "/" + repo[1]);
			}
			throw new IOException("GitHub API error HTTP " + e.getStatus() + " for " + repo[0] + "/" + repo[1]);
		}
	}

	private Match findAsset(Release release, String flavor) {
		List<Asset> zips = zips(release);
		if (zips.isEmpty()) {
			return null;
		}

		// release.json from the BigWigs packager says which zip is for which flavor
		Asset releaseJson = byName(release, "release.json");
		if (releaseJson != null) {
			PackagerFile packagerFile = null;
			try {
				packagerFile = gson.fromJson(Http.get(releaseJson.downloadUrl, Collections.<String, String>emptyMap()), PackagerFile.class);
			} catch (IOException | JsonParseException e) {
				System.out.println("Could not read release.json of " + release.tagName + ": " + e.getMessage());
			}
			if (packagerFile != null && packagerFile.releases != null) {
				for (PackagerRelease packaged : packagerFile.releases) {
					if (packaged.nolib || packaged.filename == null) {
						continue;
					}
					Asset asset = byName(release, packaged.filename);
					if (asset != null && (flavor == null || hasFlavor(packaged, flavor))) {
						return new Match(release, asset, packaged.name);
					}
				}
				return null;
			}
		}

		// No release.json, guess from the zip names like MyAddon-1.2.zip / MyAddon-1.2-classic.zip
		if (zips.size() == 1) {
			return new Match(release, zips.get(0), null);
		}
		if (flavor != null) {
			for (Asset zip : zips) {
				if (flavorFromName(zip.name).equals(flavor)) {
					return new Match(release, zip, null);
				}
			}
			return null;
		}
		return new Match(release, zips.get(0), null);
	}

	private static boolean hasFlavor(PackagerRelease packaged, String flavor) {
		if (packaged.metadata == null) {
			return false;
		}
		for (PackagerMetadata metadata : packaged.metadata) {
			if (flavor.equalsIgnoreCase(metadata.flavor)) {
				return true;
			}
		}
		return false;
	}

	/** Zip assets, without the "-nolib" variants. */
	private static List<Asset> zips(Release release) {
		List<Asset> ret = new ArrayList<Asset>();
		if (release.assets != null) {
			for (Asset asset : release.assets) {
				String name = asset.name == null ? "" : asset.name.toLowerCase();
				if (name.endsWith(".zip") && !name.contains("-nolib") && (asset.state == null || "uploaded".equals(asset.state))) {
					ret.add(asset);
				}
			}
		}
		return ret;
	}

	private static Asset byName(Release release, String name) {
		if (release.assets != null) {
			for (Asset asset : release.assets) {
				if (name.equalsIgnoreCase(asset.name)) {
					return asset;
				}
			}
		}
		return null;
	}

	private static final String[][] NAME_SUFFIXES = {
			{"forever", "-forever"},
			{"titan", "-titan"},
			{"mists", "-mists", "-mop"},
			{"cata", "-cata"},
			{"wrath", "-wrath", "-wotlkc", "-wotlk"},
			{"bcc", "-bcc", "-tbc"},
			{"classic", "-classic", "-vanilla", "-era"},
	};

	/** Flavor from a zip name: "MyAddon-1.2-classic.zip" is classic, no known suffix means mainline. */
	static String flavorFromName(String fileName) {
		String name = fileName.toLowerCase();
		if (name.endsWith(".zip")) {
			name = name.substring(0, name.length() - 4);
		}
		for (String[] suffixes : NAME_SUFFIXES) {
			for (int i = 1; i < suffixes.length; i++) {
				if (name.endsWith(suffixes[i]) || name.contains(suffixes[i] + "-") || name.contains(suffixes[i] + ".")) {
					return suffixes[0];
				}
			}
		}
		return "mainline";
	}

	/**
	 * The BigWigs packager flavor name for a CurseForge gameVersionTypeId.
	 *
	 * @return flavor or null if unknown (then any zip is taken)
	 */
	static String flavorFor(int gameVersionTypeId) {
		switch (gameVersionTypeId) {
			case 517: return "mainline";
			case 67408: return "classic";
			case 73246: return "bcc";
			case 73713: return "wrath";
			case 77522: return "cata";
			case 79434: return "mists";
			case 81212: return "titan";
			case 88568: return "forever";
			default: return null;
		}
	}

	private static final Pattern REPO_URL = Pattern.compile("^(?:https?://)?(?:www\\.)?github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)", Pattern.CASE_INSENSITIVE);

	/**
	 * @return {owner, repo} from a GitHub url like https://github.com/owner/repo/releases, or null
	 */
	public static String[] parseRepo(String url) {
		if (url == null) {
			return null;
		}
		Matcher matcher = REPO_URL.matcher(url.trim());
		if (!matcher.find()) {
			return null;
		}
		String repo = matcher.group(2);
		if (repo.toLowerCase().endsWith(".git")) {
			repo = repo.substring(0, repo.length() - 4);
		}
		if (repo.isEmpty() || repo.equals(".") || repo.equals("..")) {
			return null;
		}
		return new String[]{matcher.group(1), repo};
	}

	public static String repoUrl(String[] repo) {
		return "https://github.com/" + repo[0] + "/" + repo[1];
	}

	public static boolean sameRepo(String url1, String url2) {
		String[] a = parseRepo(url1);
		String[] b = parseRepo(url2);
		return a != null && b != null && a[0].equalsIgnoreCase(b[0]) && a[1].equalsIgnoreCase(b[1]);
	}
}
