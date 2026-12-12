package com.addondowner;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.Map;

/**
 * Small HTTP helpers shared by the addon sources (CurseForge, GitHub).
 */
public class Http {

	private static final String USER_AGENT = "AddonDowner";

	/** A non 200 answer. */
	public static class HttpStatusException extends IOException {
		private final int status;
		private final String rateLimitRemaining;
		private final String rateLimitReset;

		HttpStatusException(String url, int status, String rateLimitRemaining, String rateLimitReset) {
			super("HTTP " + status + " from " + url);
			this.status = status;
			this.rateLimitRemaining = rateLimitRemaining;
			this.rateLimitReset = rateLimitReset;
		}

		public int getStatus() { return status; }

		/** GitHub's X-RateLimit-Remaining header, null if not sent. */
		public String getRateLimitRemaining() { return rateLimitRemaining; }

		/** GitHub's X-RateLimit-Reset header (epoch seconds), null if not sent. */
		public String getRateLimitReset() { return rateLimitReset; }
	}

	public static String get(String url, Map<String, String> headers) throws IOException {
		HttpURLConnection connection = open(url, headers);
		try {
			int status = connection.getResponseCode();
			if (status != 200) {
				throw new HttpStatusException(url, status,
						connection.getHeaderField("X-RateLimit-Remaining"),
						connection.getHeaderField("X-RateLimit-Reset"));
			}
			try (InputStream in = connection.getInputStream()) {
				return readAll(in);
			}
		} finally {
			connection.disconnect();
		}
	}

	/**
	 * Downloads url to target. If hashAlgo (e.g. "SHA-1", "SHA-256") and expectedHex are given the file is verified,
	 * and an already downloaded target with the right hash is reused.
	 */
	public static File download(String url, File target, String hashAlgo, String expectedHex) throws IOException {
		boolean verify = hashAlgo != null && expectedHex != null && !expectedHex.isEmpty();
		if (verify && target.exists() && expectedHex.equalsIgnoreCase(hash(target, hashAlgo))) {
			System.out.println("Have cached " + target);
			return target;
		}
		File dir = target.getAbsoluteFile().getParentFile();
		if (!dir.exists() && !dir.mkdirs()) {
			throw new IOException("Could not create " + dir);
		}

		File tmp = new File(dir, target.getName() + ".part");
		HttpURLConnection connection = open(url, Collections.<String, String>emptyMap());
		try {
			int status = connection.getResponseCode();
			if (status != 200) {
				throw new HttpStatusException(url, status, null, null);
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

		if (verify) {
			String actual = hash(tmp, hashAlgo);
			if (!expectedHex.equalsIgnoreCase(actual)) {
				tmp.delete();
				throw new IOException("Downloaded file is corrupt (" + hashAlgo + " " + actual + ", expected " + expectedHex + ")");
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

	public static String hash(File file, String algo) throws IOException {
		try {
			MessageDigest digest = MessageDigest.getInstance(algo);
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

	/** Only keeps the last part of a file name, so a name from a server can't point outside our dir. */
	public static String safeFileName(String name) {
		String base = new File(name.replace('\\', '/')).getName();
		return base.isEmpty() || base.equals("..") ? "download.zip" : base;
	}

	private static HttpURLConnection open(String url, Map<String, String> headers) throws IOException {
		HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
		connection.setConnectTimeout(AddonDowner.HTTP_TIMEOUT);
		connection.setReadTimeout(AddonDowner.HTTP_TIMEOUT);
		connection.setInstanceFollowRedirects(true);
		connection.setRequestProperty("User-Agent", USER_AGENT);
		for (Map.Entry<String, String> header : headers.entrySet()) {
			connection.setRequestProperty(header.getKey(), header.getValue());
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
}
