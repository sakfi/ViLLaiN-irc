(() => {
  const REPO = "sakfi/ViLLaiN-irc";
  const RELEASES_API = `https://api.github.com/repos/${REPO}/releases?per_page=100`;
  const RELEASES_PAGE = `https://github.com/${REPO}/releases`;

  const FALLBACK_RELEASES = [
    {
      tag_name: "v1.0.5",
      name: "ViLLaiN Irc v1.0.5",
      published_at: "2026-12-02T05:47:00Z",
      html_url: `${RELEASES_PAGE}/tag/v1.0.5`,
      assets: [
        {
          name: "ViLLaiN-Irc-v1.0.5-release.apk",
          size: 2527068,
          download_count: 0,
          browser_download_url: `${RELEASES_PAGE}/download/v1.0.5/ViLLaiN-Irc-v1.0.5-release.apk`,
        },
      ],
      body: `### Added
- **Exit Confirmation Dialog:** Added a confirmation dialog (\`Exit ViLLaiN Irc?\`) when tapping **Exit** in the navigation drawer.

### Changed
- **Default Identity (\`Vill_User\` / \`Vill_user2\`):** Clean default identity with automatic v3 migration preserving custom nicks.
- **Randomized \`433\` Nick Collision Fallback:** Appends random two-digit suffixes (\`10–99\`) when primary and alternate nicks are in use.`,
    },
    {
      tag_name: "v1.0.4",
      name: "ViLLaiN Irc v1.0.4",
      published_at: "2026-12-02T05:18:00Z",
      html_url: `${RELEASES_PAGE}/tag/v1.0.4`,
      assets: [],
      body: `### Added
- **Automatic BDCHAT Port Fallback (\`6667\` → \`7000\` → \`9000\`):** Automatic failover across BDCHAT ports on timeout.
- **Side Drawer Exit Button & Official Website Link:** Clean \`QUIT\` + service shutdown and \`https://vircbd.vercel.app/\` link in Settings.

### Fixed
- **IRC Registration & \`#bangladesh\` Auto-Join:** Fixed pre-registration \`PING\` cookies, \`CAP\` timeouts, and \`001\` auto-join.`,
    },
    {
      tag_name: "v1.0.3",
      name: "ViLLaiN Irc v1.0.3",
      published_at: "2026-12-02T04:27:00Z",
      html_url: `${RELEASES_PAGE}/tag/v1.0.3`,
      assets: [],
      body: `### Added
- **Per-Server Auto-Join Channels & Auto-Identify (\`NickServ\` / \`SASL PLAIN\`):** Backed by Android Keystore \`CredentialVault\`.
- **Default BDCHAT Server Preset (\`irc.bdchat.com:6667\`)** with automatic \`#bangladesh\` join.`,
    },
  ];

  let latestApkUrl = RELEASES_PAGE;
  let latestTag = "v1.0.5";

  function escapeHtml(str) {
    return String(str)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function nowHHMM() {
    const d = new Date();
    return `${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}`;
  }

  // ---------------------------------------------------------------------------
  // 1. Mobile Nav Toggle
  // ---------------------------------------------------------------------------
  const menuToggle = document.getElementById("menuToggle");
  const navLinks = document.getElementById("navLinks");
  menuToggle?.addEventListener("click", () => {
    const open = navLinks.classList.toggle("open");
    menuToggle.setAttribute("aria-expanded", String(open));
  });
  navLinks?.querySelectorAll("a").forEach((a) => {
    a.addEventListener("click", () => {
      navLinks.classList.remove("open");
      menuToggle?.setAttribute("aria-expanded", "false");
    });
  });

  // ---------------------------------------------------------------------------
  // 2. Authentic mIRC Switchbar & Continuously Playing Live BDCHAT Feed
  // ---------------------------------------------------------------------------
  const simLog = document.getElementById("simLog");
  const simForm = document.getElementById("simForm");
  const simInput = document.getElementById("simInput");
  const simPortBadge = document.getElementById("simPortBadge");
  const replaySimBtn = document.getElementById("replaySimBtn");
  const liveToggleBtn = document.getElementById("liveToggleBtn");
  const liveToggleLabel = document.getElementById("liveToggleLabel");
  const switchTabs = Array.from(document.querySelectorAll(".switch-tab"));

  let simNick = "Vill_User";
  let simPort = 6667;
  let simLatency = 28;
  let activeTab = "channel"; // "status" | "channel"
  let isLive = true;
  let bootTimers = [];
  let streamTimer = null;
  let streamIndex = 0;

  const buffers = {
    status: [],
    channel: [],
  };

  function pushLine(tabName, html) {
    const entry = `<span class="log-ts">[${nowHHMM()}]</span>${html}`;
    const list = buffers[tabName];
    list.push(entry);
    if (list.length > 120) list.shift();
    if (tabName === activeTab) {
      appendDomLine(entry);
    }
  }

  function appendDomLine(entryHtml) {
    if (!simLog) return;
    const div = document.createElement("div");
    div.className = "log-line";
    div.innerHTML = entryHtml;
    simLog.appendChild(div);
    while (simLog.childNodes.length > 120) {
      simLog.removeChild(simLog.firstChild);
    }
    simLog.scrollTop = simLog.scrollHeight;
  }

  function renderActiveBuffer() {
    if (!simLog) return;
    simLog.innerHTML = "";
    buffers[activeTab].forEach(appendDomLine);
  }

  switchTabs.forEach((btn) => {
    btn.addEventListener("click", () => {
      activeTab = btn.dataset.tab === "status" ? "status" : "channel";
      switchTabs.forEach((t) => {
        const isAct = t.dataset.tab === activeTab;
        t.classList.toggle("active", isAct);
        t.setAttribute("aria-selected", String(isAct));
      });
      renderActiveBuffer();
    });
  });

  function updateLatencyBadge(port, ms) {
    simPort = port;
    simLatency = ms;
    if (simPortBadge) simPortBadge.textContent = `${simPort} • ${simLatency}ms`;
  }

  const LIVE_STREAM_EVENTS = [
    () => {
      pushLine("channel", `<span class="log-ok">* JOIN:</span> <span class="log-member">DhakaBoy</span> (~uid@BDCHAT-4A19F2C0.IP) joined #bangladesh`);
    },
    () => {
      pushLine("channel", `<span class="log-member">&lt;DhakaBoy&gt;</span> Assalamu alaikum everyone! New Android app is super fast`);
    },
    () => {
      pushLine("channel", `<span class="log-op">&lt;@ViLLaiN&gt;</span> Walaikum assalam DhakaBoy — glad ${escapeHtml(latestTag)} is running smooth on mobile.`);
    },
    () => {
      const ms = 22 + Math.floor(Math.random() * 17);
      updateLatencyBadge(simPort, ms);
      pushLine("status", `<span class="log-warn">&lt;- PING :happy.bdchat.com</span> <span class="log-ok">→ PONG (${ms}ms)</span>`);
      pushLine("channel", `<span class="log-warn">* [Watchdog]</span> Keepalive PONG from happy.bdchat.com (${ms}ms on port ${simPort})`);
    },
    () => {
      pushLine("channel", `<span class="log-op">&lt;@UDS_Radar&gt;</span> [SCAN] #bangladesh IAL 100% synced • 0 clones • flood guard armed`);
    },
    () => {
      pushLine("channel", `<span class="log-member">&lt;Arif_BD&gt;</span> Anyone testing port fallback on 5G? Switched Wi-Fi → 5G without dropping`);
    },
    () => {
      pushLine("channel", `<span class="log-op">&lt;@ViLLaiN&gt;</span> Yup, ForegroundService + 6667→7000→9000 failover handles handoffs automatically.`);
    },
    () => {
      pushLine("channel", `<span class="log-op">&lt;@UDS_Radar&gt;</span> [BLOCK] Blocked spam invite link from Guest9182 (score 75/100) — timed ban 1800s`);
    },
    () => {
      pushLine("channel", `<span class="log-quit">* QUIT:</span> Guest9182 (Kicked by @UDS_Radar: Unauthorized invite/ad link)`);
    },
    () => {
      pushLine("channel", `<span class="log-member">&lt;Nadia_99&gt;</span> Love the matte dark OLED theme, zero lag even when room is busy`);
    },
    () => {
      const ms = 24 + Math.floor(Math.random() * 14);
      updateLatencyBadge(simPort, ms);
      pushLine("status", `<span class="log-warn">&lt;- PING :happy.bdchat.com</span> <span class="log-ok">→ PONG (${ms}ms)</span>`);
      pushLine("channel", `<span class="log-ok">* [Auto-Updater]</span> Verified signed release ${escapeHtml(latestTag)} on GitHub Releases`);
    },
  ];

  function scheduleNextStreamTick() {
    clearTimeout(streamTimer);
    if (!isLive) return;
    const delay = 2500 + Math.floor(Math.random() * 1500);
    streamTimer = setTimeout(() => {
      if (!isLive) return;
      const fn = LIVE_STREAM_EVENTS[streamIndex % LIVE_STREAM_EVENTS.length];
      streamIndex++;
      fn();
      scheduleNextStreamTick();
    }, delay);
  }

  function playBootSequence() {
    bootTimers.forEach(clearTimeout);
    bootTimers = [];
    clearTimeout(streamTimer);
    buffers.status = [];
    buffers.channel = [];
    streamIndex = 0;
    updateLatencyBadge(6667, 28);
    renderActiveBuffer();

    const bootSteps = [
      [120, "status", `<span class="log-warn">* Connecting to irc.bdchat.com:6667 (BDCHAT)...</span>`],
      [120, "channel", `<span class="log-warn">* Connecting to irc.bdchat.com:6667 (BDCHAT)...</span>`],
      [520, "status", `<span class="log-ok">* TCP socket established (ForegroundService: remoteMessaging)</span>`],
      [900, "status", `<span class="log-warn">&lt;- PING :happy.bdchat.com (pre-reg cookie)</span>`],
      [1150, "status", `<span class="log-ok">-&gt; PONG :happy.bdchat.com</span>`],
      [1550, "status", `<span class="log-ok">* 001 Welcome to the BDCHAT IRC Network, ${escapeHtml(simNick)}!</span>`],
      [1550, "channel", `<span class="log-ok">* 001 Welcome to BDCHAT, ${escapeHtml(simNick)}! (happy.bdchat.com)</span>`],
      [2000, "channel", `<span class="log-ok">* JOIN: Auto-joining #bangladesh...</span>`],
      [2450, "channel", `<span class="log-ok">* Now talking in #bangladesh (Topic: Official BDCHAT Room)</span>`],
      [2900, "channel", `<span class="log-op">&lt;@ViLLaiN&gt;</span> Welcome to #bangladesh! Type <span class="log-warn">/help</span>, <span class="log-warn">/whois Vill_User</span>, or <span class="log-warn">/port</span> below.`],
    ];

    bootSteps.forEach(([ms, tab, html]) => {
      bootTimers.push(setTimeout(() => pushLine(tab, html), ms));
    });

    bootTimers.push(setTimeout(() => scheduleNextStreamTick(), 3400));
  }

  liveToggleBtn?.addEventListener("click", () => {
    isLive = !isLive;
    liveToggleBtn.classList.toggle("paused", !isLive);
    liveToggleBtn.setAttribute("aria-pressed", String(isLive));
    if (liveToggleLabel) liveToggleLabel.textContent = isLive ? "LIVE" : "PAUSED";
    if (isLive) {
      scheduleNextStreamTick();
    } else {
      clearTimeout(streamTimer);
    }
  });

  function handleSimCommand(raw) {
    const text = raw.trim();
    if (!text) return;

    if (text.startsWith("/")) {
      const parts = text.slice(1).split(/\s+/);
      const cmd = parts[0].toLowerCase();
      const args = parts.slice(1).join(" ");

      if (cmd === "help") {
        pushLine(activeTab, `<span class="log-warn">* Commands:</span> /help, /whois &lt;nick&gt;, /port, /clonescan, /nick &lt;name&gt;, /me &lt;action&gt;, /clear`);
      } else if (cmd === "whois") {
        const target = args || simNick;
        pushLine(activeTab, `<span class="log-warn">* [WHOIS]</span> ${escapeHtml(target)} (${escapeHtml(target.toLowerCase())}@BDCHAT-Mobile.IP) — ViLLaiN Irc Android`);
        pushLine(activeTab, `<span class="log-ok">* [WHOIS]</span> Channels: #bangladesh | Server: happy.bdchat.com | Idle: 0s`);
      } else if (cmd === "port") {
        const order = [6667, 7000, 9000];
        const nextPort = order[(order.indexOf(simPort) + 1) % order.length];
        pushLine("status", `<span class="log-warn">* Port ${simPort} failover → connecting irc.bdchat.com:${nextPort}...</span>`);
        pushLine("channel", `<span class="log-warn">* Port ${simPort} failover → switching to irc.bdchat.com:${nextPort}...</span>`);
        const nextMs = 22 + (nextPort % 17);
        updateLatencyBadge(nextPort, nextMs);
        setTimeout(() => {
          pushLine("status", `<span class="log-ok">* Reconnected on irc.bdchat.com:${nextPort} (${nextMs}ms)</span>`);
          pushLine("channel", `<span class="log-ok">* Reconnected cleanly on port ${nextPort} — #bangladesh synced</span>`);
        }, 420);
      } else if (cmd === "clonescan") {
        pushLine("channel", `<span class="log-op">&lt;@UDS_Radar&gt;</span> Scanning IAL hosts in #bangladesh...`);
        setTimeout(() => {
          pushLine("channel", `<span class="log-ok">* [UDS] 0 clones detected in #bangladesh (IAL 100% synced)</span>`);
        }, 350);
      } else if (cmd === "nick" && args) {
        const old = simNick;
        simNick = args.split(/\s+/)[0].slice(0, 20);
        pushLine("channel", `<span class="log-ok">* ${escapeHtml(old)} is now known as ${escapeHtml(simNick)}</span>`);
      } else if (cmd === "me" && args) {
        pushLine("channel", `<span class="log-action">* ${escapeHtml(simNick)} ${escapeHtml(args)}</span>`);
      } else if (cmd === "clear") {
        buffers[activeTab] = [];
        renderActiveBuffer();
      } else {
        pushLine(activeTab, `<span class="log-quit">* Unknown command /${escapeHtml(cmd)}. Try /help.</span>`);
      }
    } else {
      pushLine("channel", `<span class="log-nick">&lt;${escapeHtml(simNick)}&gt;</span> ${escapeHtml(text)}`);
      if (/hi|hello|salam|hey/i.test(text)) {
        setTimeout(() => {
          pushLine("channel", `<span class="log-op">&lt;@ViLLaiN&gt;</span> Walaikum Assalam ${escapeHtml(simNick)}! Grab ${escapeHtml(latestTag)} to join live.`);
        }, 550);
      }
    }
  }

  simForm?.addEventListener("submit", (e) => {
    e.preventDefault();
    if (!simInput) return;
    handleSimCommand(simInput.value);
    simInput.value = "";
  });

  document.querySelectorAll(".cmd-chip").forEach((chip) => {
    chip.addEventListener("click", () => {
      const cmd = chip.getAttribute("data-cmd");
      if (cmd) handleSimCommand(cmd);
    });
  });

  replaySimBtn?.addEventListener("click", playBootSequence);
  playBootSequence();

  // ---------------------------------------------------------------------------
  // 3. Smart Port Fallback Interactive Bento Widget
  // ---------------------------------------------------------------------------
  const simulateFailoverBtn = document.getElementById("simulateFailoverBtn");
  const portDemoStatus = document.getElementById("portDemoStatus");
  const portNodes = Array.from(document.querySelectorAll("#portStepper .port-node"));
  let failoverRunning = false;

  simulateFailoverBtn?.addEventListener("click", () => {
    if (failoverRunning) return;
    failoverRunning = true;
    simulateFailoverBtn.disabled = true;

    const resetNodes = () => portNodes.forEach((n) => n.classList.remove("active", "failed", "connected"));
    resetNodes();
    portNodes[0].classList.add("active");
    portDemoStatus.textContent = "Connecting to irc.bdchat.com:6667...";

    setTimeout(() => {
      portNodes[0].classList.remove("active");
      portNodes[0].classList.add("failed");
      portNodes[1].classList.add("active");
      portDemoStatus.textContent = "Port 6667 timed out → trying 7000...";
    }, 900);

    setTimeout(() => {
      portNodes[1].classList.remove("active");
      portNodes[1].classList.add("failed");
      portNodes[2].classList.add("active");
      portDemoStatus.textContent = "Port 7000 blocked → switching to 9000...";
    }, 1850);

    setTimeout(() => {
      portNodes[2].classList.remove("active");
      portNodes[2].classList.add("connected");
      portDemoStatus.textContent = "✓ Connected on irc.bdchat.com:9000 (#bangladesh joined)";
      failoverRunning = false;
      simulateFailoverBtn.disabled = false;
    }, 2800);
  });

  // ---------------------------------------------------------------------------
  // 4. Interactive 3-Step Install Guide
  // ---------------------------------------------------------------------------
  const INSTALL_STEPS = [
    {
      title: "1. Download the Signed Release APK",
      desc: `Tap the Download APK button on this page (or scan the QR code from your phone). The signed <code>ViLLaiN-Irc-release.apk</code> (~2.4 MB) saves directly to your Android Downloads folder.`,
      mockup: () => `<div style="color:var(--crimson-hover);font-weight:700;margin-bottom:6px;">[Chrome / Files]</div>
        <div>Downloading ViLLaiN-Irc-${escapeHtml(latestTag)}-release.apk</div>
        <div style="color:var(--emerald);margin-top:4px;">✓ 2.41 MB &bull; Signed &amp; apksigner Verified</div>
        <div style="color:var(--muted);margin-top:8px;">Tap the download notification to launch Android Package Installer.</div>`,
    },
    {
      title: '2. Allow "Install Unknown Apps"',
      desc: `Because ViLLaiN Irc is distributed directly via GitHub Releases, Android may prompt you once to allow your browser or Files app to install APKs. Toggle <strong>Allow from this source</strong> and tap <strong>Install</strong>.`,
      mockup: () => `<div style="color:var(--amber);font-weight:700;margin-bottom:6px;">[Android Settings]</div>
        <div>Install unknown apps &rarr; Chrome</div>
        <div style="color:var(--emerald);margin-top:6px;">[●] Allow from this source</div>
        <div style="color:var(--muted);margin-top:8px;">One-time Android security check. Future in-app updates work automatically.</div>`,
    },
    {
      title: "3. Open ViLLaiN Irc & Tap Connect",
      desc: `Launch <strong>ViLLaiN Irc</strong> — <strong>BDCHAT</strong> (<code>irc.bdchat.com:6667</code>) with automatic <code>7000/9000</code> fallback and <code>#bangladesh</code> auto-join is pre-configured. Tap <strong>Connect</strong> and start chatting!`,
      mockup: () => `<div style="color:var(--crimson-hover);font-weight:700;margin-bottom:6px;">[ViLLaiN Irc]</div>
        <div>Server: BDCHAT (6667 &rarr; 7000 &rarr; 9000)</div>
        <div>Identity: Vill_User / Vill_user2</div>
        <div style="color:var(--emerald);margin-top:6px;">✓ Auto-joined #bangladesh</div>`,
    },
  ];

  let currentStep = 0;
  const stepTabs = Array.from(document.querySelectorAll(".step-tab"));
  const stepTitle = document.getElementById("stepTitle");
  const stepDesc = document.getElementById("stepDesc");
  const stepMockup = document.getElementById("stepMockup");
  const prevStepBtn = document.getElementById("prevStepBtn");
  const nextStepBtn = document.getElementById("nextStepBtn");

  function renderInstallStep(idx) {
    currentStep = (idx + INSTALL_STEPS.length) % INSTALL_STEPS.length;
    const data = INSTALL_STEPS[currentStep];
    stepTabs.forEach((tab, i) => {
      const active = i === currentStep;
      tab.classList.toggle("active", active);
      tab.setAttribute("aria-selected", String(active));
    });
    if (stepTitle) stepTitle.textContent = data.title;
    if (stepDesc) stepDesc.innerHTML = data.desc;
    if (stepMockup) stepMockup.innerHTML = data.mockup();
  }

  stepTabs.forEach((tab) => {
    tab.addEventListener("click", () => renderInstallStep(Number(tab.dataset.step)));
  });
  prevStepBtn?.addEventListener("click", () => renderInstallStep(currentStep - 1));
  nextStepBtn?.addEventListener("click", () => renderInstallStep(currentStep + 1));

  // ---------------------------------------------------------------------------
  // 5. QR Code Modal
  // ---------------------------------------------------------------------------
  const qrModal = document.getElementById("qrModal");
  const openQrBtn = document.getElementById("openQrBtn");
  const closeQrBtn = document.getElementById("closeQrBtn");
  const qrImage = document.getElementById("qrImage");
  const qrUrlLabel = document.getElementById("qrUrlLabel");
  const qrDirectBtn = document.getElementById("qrDirectBtn");
  const copyQrLinkBtn = document.getElementById("copyQrLinkBtn");

  function updateQrModal(url) {
    const target = url || RELEASES_PAGE;
    if (qrImage) {
      qrImage.src = `https://api.qrserver.com/v1/create-qr-code/?size=280x280&qzone=2&ecc=M&data=${encodeURIComponent(target)}`;
    }
    if (qrUrlLabel) qrUrlLabel.textContent = target;
    if (qrDirectBtn) qrDirectBtn.href = target;
  }

  function setQrOpen(open) {
    qrModal?.classList.toggle("open", open);
    if (open) updateQrModal(latestApkUrl);
  }

  openQrBtn?.addEventListener("click", () => setQrOpen(true));
  closeQrBtn?.addEventListener("click", () => setQrOpen(false));
  qrModal?.addEventListener("click", (e) => {
    if (e.target === qrModal) setQrOpen(false);
  });
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape") setQrOpen(false);
  });

  copyQrLinkBtn?.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(latestApkUrl);
      copyQrLinkBtn.textContent = "Copied!";
      setTimeout(() => { copyQrLinkBtn.textContent = "Copy APK Link"; }, 1800);
    } catch {
      copyQrLinkBtn.textContent = "Copy Failed";
    }
  });

  // ---------------------------------------------------------------------------
  // 6. Markdown-to-Safe-HTML Renderer & Cumulative GitHub Releases Fetcher
  // ---------------------------------------------------------------------------
  function renderReleaseMarkdown(md) {
    if (!md || !md.trim()) return "<p>No release notes provided.</p>";
    const lines = md.split(/\r?\n/);
    let html = "";
    let inList = false;

    const inlineFmt = (s) =>
      escapeHtml(s)
        .replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>")
        .replace(/`([^`]+)`/g, "<code>$1</code>");

    for (const raw of lines) {
      const line = raw.trim();
      if (!line || line === "---") {
        if (inList) { html += "</ul>"; inList = false; }
        continue;
      }
      if (line.startsWith("### ") || line.startsWith("## ")) {
        if (inList) { html += "</ul>"; inList = false; }
        html += `<h4>${inlineFmt(line.replace(/^#{2,3}\s+/, ""))}</h4>`;
      } else if (line.startsWith("- ") || line.startsWith("* ")) {
        if (!inList) { html += "<ul>"; inList = true; }
        html += `<li>${inlineFmt(line.slice(2))}</li>`;
      } else {
        if (inList) { html += "</ul>"; inList = false; }
        html += `<p>${inlineFmt(line)}</p>`;
      }
    }
    if (inList) html += "</ul>";
    return html;
  }

  function findApkAsset(release) {
    const assets = Array.isArray(release.assets) ? release.assets : [];
    return (
      assets.find((a) => a.name && a.name.endsWith("-release.apk")) ||
      assets.find((a) => a.name && a.name.endsWith(".apk")) ||
      null
    );
  }

  function formatDate(iso) {
    if (!iso) return "";
    const d = new Date(iso);
    return isNaN(d.getTime())
      ? ""
      : d.toLocaleDateString(undefined, { year: "numeric", month: "short", day: "numeric" });
  }

  function applyReleases(releases) {
    if (!Array.isArray(releases) || releases.length === 0) return;

    const latest = releases[0];
    const latestApk = findApkAsset(latest);
    latestTag = latest.tag_name || "v1.0.5";
    latestApkUrl = latestApk?.browser_download_url || latest.html_url || RELEASES_PAGE;

    // Sum every .apk asset's download_count across ALL releases
    let totalDownloads = 0;
    for (const rel of releases) {
      const assets = Array.isArray(rel.assets) ? rel.assets : [];
      for (const asset of assets) {
        if (asset.name && asset.name.toLowerCase().endsWith(".apk")) {
          totalDownloads += Number(asset.download_count) || 0;
        }
      }
    }

    const latestDownloads = (Array.isArray(latest.assets) ? latest.assets : [])
      .filter((a) => a.name && a.name.toLowerCase().endsWith(".apk"))
      .reduce((sum, a) => sum + (Number(a.download_count) || 0), 0);

    const sizeMb = latestApk?.size ? `${(latestApk.size / (1024 * 1024)).toFixed(2)} MB` : "2.41 MB";

    const navPill = document.getElementById("navVersionPill");
    const navBtn = document.getElementById("navDownloadBtn");
    const heroBtn = document.getElementById("heroDownloadBtn");
    const heroLabel = document.getElementById("heroDownloadLabel");
    const statTotal = document.getElementById("statTotalDownloads");
    const statVersion = document.getElementById("statVersion");
    const statSize = document.getElementById("statSize");
    const statLatest = document.getElementById("statLatestDownloads");
    const changelogTotal = document.getElementById("changelogTotalDownloads");
    const bannerTitle = document.getElementById("bannerReleaseTitle");
    const bannerSub = document.getElementById("bannerReleaseSub");
    const bannerBtn = document.getElementById("bannerDownloadBtn");

    if (navPill) navPill.textContent = latestTag;
    if (statTotal) statTotal.textContent = totalDownloads.toLocaleString();
    if (statVersion) statVersion.textContent = latestTag;
    if (statSize) statSize.textContent = sizeMb;
    if (statLatest) statLatest.textContent = `${latestDownloads.toLocaleString()} DLs`;
    if (changelogTotal) changelogTotal.textContent = `Total Downloads: ${totalDownloads.toLocaleString()}`;
    if (heroLabel) heroLabel.textContent = `Download APK (${latestTag})`;

    [navBtn, heroBtn, bannerBtn].forEach((el) => {
      if (!el) return;
      el.href = latestApkUrl;
      if (latestApk?.name) el.setAttribute("download", latestApk.name);
    });

    if (bannerTitle) bannerTitle.textContent = latest.name || `ViLLaiN Irc ${latestTag}`;
    if (bannerSub) {
      const dateStr = formatDate(latest.published_at);
      bannerSub.textContent = `${sizeMb} • ${latestDownloads.toLocaleString()} downloads • Released ${dateStr || "Recently"} • Signed & Verified`;
    }

    renderInstallStep(currentStep);

    // Render Expandable Accordion
    const accordion = document.getElementById("releasesAccordion");
    if (!accordion) return;
    accordion.innerHTML = "";

    releases.forEach((rel, index) => {
      const apk = findApkAsset(rel);
      const dateStr = formatDate(rel.published_at);
      const sizeStr = apk?.size ? `${(apk.size / (1024 * 1024)).toFixed(2)} MB` : "";
      const dlStr = typeof apk?.download_count === "number" ? `${apk.download_count.toLocaleString()} DLs` : "";
      const item = document.createElement("div");
      item.className = index === 0 ? "acc-item open" : "acc-item";

      item.innerHTML = `
        <button type="button" class="acc-header" aria-expanded="${index === 0}">
          <div class="acc-left">
            <span class="acc-tag">${escapeHtml(rel.tag_name || "Release")}</span>
            ${index === 0 ? '<span class="version-badge">LATEST</span>' : ""}
            <span class="acc-meta">${escapeHtml([dateStr, sizeStr, dlStr].filter(Boolean).join(" • "))}</span>
          </div>
          <span class="acc-chevron">▾</span>
        </button>
        <div class="acc-body">
          ${renderReleaseMarkdown(rel.body)}
          <div class="acc-footer">
            ${
              apk?.browser_download_url
                ? `<a class="btn btn-primary btn-sm" href="${escapeHtml(apk.browser_download_url)}" download="${escapeHtml(apk.name)}">Download ${escapeHtml(apk.name)}</a>`
                : ""
            }
            <a class="btn btn-secondary btn-sm" href="${escapeHtml(rel.html_url || RELEASES_PAGE)}" target="_blank" rel="noopener noreferrer">View on GitHub</a>
          </div>
        </div>
      `;

      const headerBtn = item.querySelector(".acc-header");
      headerBtn?.addEventListener("click", () => {
        const isOpen = item.classList.toggle("open");
        headerBtn.setAttribute("aria-expanded", String(isOpen));
      });

      accordion.appendChild(item);
    });
  }

  async function loadReleases() {
    try {
      const res = await fetch(RELEASES_API, {
        headers: { Accept: "application/vnd.github+json" },
        cache: "no-store",
      });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const data = await res.json();
      if (Array.isArray(data) && data.length > 0) {
        applyReleases(data);
        return;
      }
      applyReleases(FALLBACK_RELEASES);
    } catch {
      applyReleases(FALLBACK_RELEASES);
    }
  }

  loadReleases();
})();
