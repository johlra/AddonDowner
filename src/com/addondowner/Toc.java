package com.addondowner;

import java.util.ArrayList;
import java.util.List;

/**
 * Created by johlar on 01/04/15.
 */
public class Toc {
	private String name;
	private String title;
	private String version;
	private Long crc;

	public Toc(String name, String title, String version, Long crc) {
		this.name = name;
		this.title = title;
		this.version = version;
		this.crc = crc;
	}

	public Toc(String fileName, StringBuilder fileContent, long crc) {
		String version = tocField(fileContent, "X-Curse-Packaged-Version");
		if (version.isEmpty()) {
			version = tocField(fileContent, "Version");
		}

		String title = tocField(fileContent, "X-Curse-Project-Name");
		if (title.isEmpty()) {
			title = tocField(fileContent, "Title");
		}

		this.name = fileName;
		this.title = title;
		this.version = version;
		this.crc = crc;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getVersion() {
		return version;
	}

	public void setVersion(String version) {
		this.version = version;
	}

	public Long getCrc() {
		return crc;
	}

	public void setCrc(Long crc) {
		this.crc = crc;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public static String getUniqueVersion(List<Toc> tocs) {
		String version = "";
		if (tocs.size() == 1) {
			version = tocs.get(0).getVersion();
		} else {
			List<String> uniqueVersion = new ArrayList<String>();
			for (Toc toc : tocs) {
				if (!uniqueVersion.contains(toc.getVersion()) && !toc.getVersion().equals("")) {
					uniqueVersion.add(toc.getVersion());
				}
			}
			for (String ver : uniqueVersion) {
				if (version.length() > 0) {
					version += ", ";
				}
				version += ver;
			}
		}
		return version;
	}

	public static String getUniqueTitle(List<Toc> tocs) {
		String title = "";
		if (tocs.size() == 1) {
			title = tocs.get(0).getTitle();
		} else {
			List<String> uniqueTitle = new ArrayList<String>();
			for (Toc toc : tocs) {
				if (!uniqueTitle.contains(toc.getTitle()) && !toc.getTitle().equals("")) {
					uniqueTitle.add(toc.getTitle());
				}
			}
			for (String t : uniqueTitle) {
				if (title.length() > 0) {
					title += ", ";
				}
				title += t;
			}
		}
		return title;
	}

	/** Value of a "## Key: value" line, "" if missing. */
	private String tocField(CharSequence content, String key) {
		for (String line : content.toString().split("\r?\n")) {
			String trimmed = line.replace("﻿", "").trim();
			if (!trimmed.startsWith("##")) {
				continue;
			}
			String rest = trimmed.substring(2).trim();
			int colon = rest.indexOf(':');
			if (colon > 0 && rest.substring(0, colon).trim().equalsIgnoreCase(key)) {
				return removeColorMeta(rest.substring(colon + 1)).trim();
			}
		}
		return "";
	}

	private String removeColorMeta(String data) {
		// ## Title:|cffffe00a<|r|cffff7d0aDBM|r|cffffe00a>|r |cff69ccf0Blackrock Foundry|r
		return data.replaceAll("(\\|[0-9a-fA-F]{9})|(\\|r)", "");
	}

}
