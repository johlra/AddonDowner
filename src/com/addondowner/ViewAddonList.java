package com.addondowner;

import javax.swing.*;
import java.awt.event.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows the addon list as text (name;url;projectId per line) so it can be copied to another computer,
 * and imports such a list.
 */
public class ViewAddonList extends JDialog {
	private JPanel contentPane;
	private JButton buttonCancel;
	private JTextPane textPane1;
	private JButton importButton;
	private JTextPane helpTextPane;

	public ViewAddonList() {
		StringBuilder list = new StringBuilder();
		synchronized (AddonDowner.allAddons) {
			for (Addon addon : AddonDowner.allAddons) {
				list.append(addon.getName()).append(";").append(addon.getUrl()).append(";").append(addon.getProjectId()).append("\n");
			}
		}
		textPane1.setText(list.toString());

		setContentPane(contentPane);
		setModal(true);
		getRootPane().setDefaultButton(buttonCancel);

		importButton.addActionListener(new ActionListener() {
			@Override
			public void actionPerformed(ActionEvent e) {
				onOK();
			}
		});

		buttonCancel.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent e) {
				onCancel();
			}
		});

		// call onCancel() when cross is clicked
		setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
		addWindowListener(new WindowAdapter() {
			public void windowClosing(WindowEvent e) {
				onCancel();
			}
		});

		// call onCancel() on ESCAPE
		contentPane.registerKeyboardAction(new ActionListener() {
			public void actionPerformed(ActionEvent e) {
				onCancel();
			}
		}, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);

	}

	private void onOK() {
		String[] lines = textPane1.getText().split("\n");
		List<FetchNewAddonWorker> workers = new ArrayList<FetchNewAddonWorker>();
		for (String line : lines) {
			if (line.trim().isEmpty()) {
				continue;
			}
			String[] cols = line.split(";");
			String name = "";
			String url = "";
			int projectId = 0;
			if (cols.length >= 3 && isNumber(cols[0])) {
				// old format: id;name;url (the id was the local list id, not usable)
				name = cols[1].trim();
				url = cols[2].trim();
			} else if (cols.length >= 3) {
				// name;url;projectId
				name = cols[0].trim();
				url = cols[1].trim();
				projectId = CurseForge.parseProjectId(cols[2]);
			} else if (cols.length == 2) {
				name = cols[0].trim();
				url = cols[1].trim();
			} else {
				url = cols[0].trim();
			}
			if (projectId == 0) {
				projectId = CurseForge.parseProjectId(url);
			}

			// With a project id the worker sorts out duplicates itself (and upgrades old entries without one)
			boolean hasAddon = false;
			if (projectId == 0) {
				synchronized (AddonDowner.allAddons) {
					for (Addon listAddon : AddonDowner.allAddons) {
						if ((!name.isEmpty() && listAddon.getName().equalsIgnoreCase(name)) || listAddon.getUrl().equalsIgnoreCase(url)) {
							hasAddon = true;
						}
					}
				}
			}

			if (!hasAddon) {
				FetchNewAddonWorker fetchNewAddonWorker = new FetchNewAddonWorker(url, projectId, helpTextPane);
				workers.add(fetchNewAddonWorker);
				fetchNewAddonWorker.execute();
			}
		}

		boolean fetching = true;
		while (fetching) {
			fetching = false;
			StringBuilder progress = new StringBuilder();
			for (FetchNewAddonWorker fetchNewAddonWorker : workers) {
				progress.append(fetchNewAddonWorker.getProgressText());
				if (!fetchNewAddonWorker.isDone()) {
					fetching = true;
				}
			}
			helpTextPane.setText(progress.toString());
			try {
				Thread.sleep(100);
			} catch (InterruptedException e) {
				e.printStackTrace();
			}
		}
		Addon.saveAddonListToJson(AddonDowner.allAddons);
		dispose();
	}

	private static boolean isNumber(String s) {
		return s.trim().matches("\\d+");
	}

	private void onCancel() {
		dispose();
	}

	public static void main(String[] args) {
		ViewAddonList dialog = new ViewAddonList();
		dialog.pack();
		dialog.setVisible(true);
		System.exit(0);
	}
}
