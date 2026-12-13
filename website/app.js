(() => {
  const REPO = "sakfi/ViLLaiN-irc";
  const RELEASES_API = `https://api.github.com/repos/${REPO}/releases?per_page=100`;
  const RELEASES_PAGE = `https://github.com/${REPO}/releases`;
  const prefersReducedMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  const FALLBACK_RELEASES = [
    {
      tag_name: "v1.2.0",
      name: "ViLLaiN Irc v1.2.0",
      published_at: "2026-12-08T06:55:00Z",
      html_url: `${RELEASES_PAGE}/tag/v1.2.0`,
      assets: [
        {
          name: "ViLLaiN-Irc-v1.2.0-release.apk",
          size: 2560000,
          download_count: 0,
          browser_download_url: `${RELEASES_PAGE}/download/v1.2.0/ViLLaiN-Irc-v1.2.0-release.apk`,
        },
      ],
      body: `### Added
- **Drawer Context Menus & PM Unread Badges:** Long-press actions for servers, channels, and PMs, plus unread PM badges (\`1\`, \`3\`, \`9+\`) and tappable in-channel PM alerts.
- **IME Auto-Scroll & Nick Mention Highlighting:** Soft-keyboard viewport-shrink auto-scroll and bold crimson highlighting when your active nick is mentioned.
- **Modular UI State Holders & Accessibility:** Decomposed \`MainViewModel\` into focused state holders with leaf \`collectAsStateWithLifecycle()\`, \`48dp\` touch targets, and TalkBack semantics.`,
    },
    {
      tag_name: "v1.1.0",
      name: "ViLLaiN Irc v1.1.0",
      published_at: "2026-12-03T02:05:00Z",
      html_url: `${RELEASES_PAGE}/tag/v1.1.0`,
      assets: [],
      body: `### Added
- **IRCv3 & Networking Reliability:** Decoupled read-loop queries, multi-line \`CAP LS 302\`, 512-byte line splitting, 400-byte SASL chunking, and atomic \`IrcConnectionManager\`.
- **Room v4 Database & Defense Scalability:** \`MIGRATION_3_4\` with \`@Upsert\`, FTS4 stripped search, log retention pruning, and TTL/capacity bounds.`,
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
  let latestTag = "v1.2.0";
  let latestSizeMb = "2.41 MB";
  let latestTotalDownloads = 0;
  let statsRevealed = false;
  let hasLiveTotalCount = false;

  // Centralized timer registries for leak-free cleanup
  const simTimers = new Set();
  const widgetTimers = new Set();

  function trackTimer(registry, fn, delayMs) {
    const id = setTimeout(() => {
      registry.delete(id);
      fn();
    }, delayMs);
    registry.add(id);
    return id;
  }

  function clearTimerRegistry(registry) {
    registry.forEach(clearTimeout);
    registry.clear();
  }

  function escapeHtml(str) {
    return String(str)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  function safeHttpsUrl(url, fallback = RELEASES_PAGE) {
    if (typeof url === "string") {
      const trimmed = url.trim();
      if (/^https:\/\//i.test(trimmed)) return trimmed;
    }
    return fallback;
  }

  function randInt(min, max) {
    return min + Math.floor(Math.random() * (max - min + 1));
  }

  function pickRandom(arr) {
    return arr[Math.floor(Math.random() * arr.length)];
  }

  function randomHex8() {
    const chars = "0123456789ABCDEF";
    let out = "";
    for (let i = 0; i < 8; i++) out += chars[Math.floor(Math.random() * 16)];
    return out;
  }

  function nowHHMM() {
    const d = new Date();
    return `${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}`;
  }

  function getDhakaHour() {
    try {
      const h = new Intl.DateTimeFormat("en-US", {
        timeZone: "Asia/Dhaka",
        hour: "numeric",
        hour12: false,
      }).format(new Date());
      return Number(h) % 24;
    } catch {
      return new Date().getHours();
    }
  }

  function getDhakaGreeting() {
    const hour = getDhakaHour();
    if (hour >= 5 && hour < 12) {
      return {
        period: "morning",
        line: "Shuvo sokal #bangladesh! Cha niye IRC on korlam.",
        reply: "Shuvo sokal! Fresh morning vibes on BDCHAT.",
      };
    }
    if (hour >= 12 && hour < 17) {
      return {
        period: "afternoon",
        line: "Shuvo dupur everyone — Dhaka heat is wild today, chilling in #bangladesh.",
        reply: "Dupurer adda choluk! Stay cool and hydrated.",
      };
    }
    if (hour >= 17 && hour < 22) {
      return {
        period: "evening",
        line: "Shuvo shondha sobai! Office theke fere BDCHAT open korlam.",
        reply: "Shuvo shondha! Evening crowd is picking up nicely.",
      };
    }
    return {
      period: "late-night",
      line: "Late-night #bangladesh adda gang still awake? OLED dark mode saves my eyes.",
      reply: "Night owls always hold down #bangladesh — zero eye strain on #09090B.",
    };
  }

  // ---------------------------------------------------------------------------
  // 1. Hardware-Accelerated Scroll Progress, Navbar State, Parallax & Reveals
  // ---------------------------------------------------------------------------
  const navbar = document.getElementById("navbar");
  const scrollProgressBar = document.getElementById("scrollProgressBar");
  const heroParallaxWrap = document.getElementById("heroParallaxWrap");
  const navSpyLinks = Array.from(document.querySelectorAll(".nav-links a[data-spy]"));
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

  let scrollRafPending = false;
  function updateScrollEffects() {
    scrollRafPending = false;
    const scrollY = window.scrollY || window.pageYOffset || 0;
    const maxScroll = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
    const progress = Math.min(1, Math.max(0, scrollY / maxScroll));

    if (scrollProgressBar) {
      scrollProgressBar.style.transform = `scaleX(${progress.toFixed(4)})`;
    }
    if (navbar) {
      navbar.classList.toggle("scrolled", scrollY > 40);
    }
    if (heroParallaxWrap) {
      if (!prefersReducedMotion && window.innerWidth > 960 && scrollY < window.innerHeight * 1.15) {
        const offsetY = Math.min(26, scrollY * 0.055);
        heroParallaxWrap.style.transform = `translate3d(0, ${offsetY.toFixed(1)}px, 0)`;
      } else {
        heroParallaxWrap.style.transform = "";
      }
    }
  }

  window.addEventListener(
    "scroll",
    () => {
      if (!scrollRafPending) {
        scrollRafPending = true;
        requestAnimationFrame(updateScrollEffects);
      }
    },
    { passive: true }
  );
  window.addEventListener("resize", () => requestAnimationFrame(updateScrollEffects), { passive: true });
  updateScrollEffects();

  // Scroll-Spy Navbar via IntersectionObserver
  const spyTargets = [
    { id: "demo", el: document.getElementById("demo-section") },
    { id: "features", el: document.getElementById("features") },
    { id: "changelog", el: document.getElementById("changelog") },
    { id: "install", el: document.getElementById("install") },
  ].filter((t) => t.el);

  function setActiveSpy(id) {
    navSpyLinks.forEach((link) => {
      link.classList.toggle("active", link.dataset.spy === id);
    });
  }

  if ("IntersectionObserver" in window && spyTargets.length > 0) {
    const spyObserver = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) {
            const match = spyTargets.find((t) => t.el === entry.target);
            if (match) setActiveSpy(match.id);
          }
        }
      },
      { rootMargin: "-38% 0px -52% 0px", threshold: 0 }
    );
    spyTargets.forEach((t) => spyObserver.observe(t.el));
  }

  // Staggered Section & Bento Card Reveals
  const revealObserver =
    "IntersectionObserver" in window && !prefersReducedMotion
      ? new IntersectionObserver(
          (entries, obs) => {
            for (const entry of entries) {
              if (entry.isIntersecting) {
                entry.target.classList.add("is-visible");
                obs.unobserve(entry.target);
              }
            }
          },
          { threshold: 0.12 }
        )
      : null;

  function registerReveals(root = document) {
    const nodes = Array.from(root.querySelectorAll(".reveal:not(.is-visible)"));
    nodes.forEach((el) => {
      const idx = Number(el.dataset.revealIndex || 0);
      el.style.setProperty("--reveal-delay", `${Math.min(idx, 8) * 60}ms`);
      if (revealObserver) {
        revealObserver.observe(el);
      } else {
        el.classList.add("is-visible");
      }
    });
  }
  registerReveals();

  // Tactical Pointer Spotlight on Bento Cards (Desktop hover)
  const canHover = window.matchMedia("(hover: hover)").matches;
  if (canHover && !prefersReducedMotion) {
    document.querySelectorAll(".bento-card").forEach((card) => {
      card.addEventListener(
        "pointermove",
        (e) => {
          const rect = card.getBoundingClientRect();
          card.style.setProperty("--mouse-x", `${(e.clientX - rect.left).toFixed(1)}px`);
          card.style.setProperty("--mouse-y", `${(e.clientY - rect.top).toFixed(1)}px`);
        },
        { passive: true }
      );
    });
  }

  // Animated Total Downloads Count-Up
  const statTotalEl = document.getElementById("statTotalDownloads");
  const releaseStatsEl = document.getElementById("releaseStats");
  let countUpRaf = null;

  function animateTotalDownloads(targetValue) {
    if (!statTotalEl) return;
    if (countUpRaf) cancelAnimationFrame(countUpRaf);
    const target = Math.max(0, Number(targetValue) || 0);
    if (prefersReducedMotion || target === 0) {
      statTotalEl.textContent = target.toLocaleString();
      return;
    }
    const duration = 760;
    const start = performance.now();
    const step = (now) => {
      const t = Math.min(1, (now - start) / duration);
      const eased = 1 - Math.pow(1 - t, 3);
      statTotalEl.textContent = Math.round(target * eased).toLocaleString();
      if (t < 1) {
        countUpRaf = requestAnimationFrame(step);
      } else {
        statTotalEl.textContent = target.toLocaleString();
        countUpRaf = null;
      }
    };
    countUpRaf = requestAnimationFrame(step);
  }

  if (releaseStatsEl && "IntersectionObserver" in window) {
    const statsObs = new IntersectionObserver(
      (entries, obs) => {
        for (const entry of entries) {
          if (entry.isIntersecting) {
            statsRevealed = true;
            if (hasLiveTotalCount) animateTotalDownloads(latestTotalDownloads);
            obs.unobserve(entry.target);
          }
        }
      },
      { threshold: 0.2 }
    );
    statsObs.observe(releaseStatsEl);
  } else {
    statsRevealed = true;
  }

  // Mobile Sticky Download Bar (< 768px)
  const mobileStickyBar = document.getElementById("mobileStickyBar");
  const heroCtaEl = document.getElementById("heroCta");
  const footerDownloadEl = document.getElementById("footerDownloadBtn");
  let heroCtaVisible = true;
  let footerVisible = false;

  function syncMobileStickyBar() {
    if (!mobileStickyBar) return;
    const show = !heroCtaVisible && !footerVisible;
    mobileStickyBar.classList.toggle("visible", show);
    mobileStickyBar.setAttribute("aria-hidden", String(!show));
  }

  if ("IntersectionObserver" in window && mobileStickyBar) {
    const stickyObs = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.target === heroCtaEl) heroCtaVisible = entry.isIntersecting;
          if (entry.target === footerDownloadEl) footerVisible = entry.isIntersecting;
        }
        syncMobileStickyBar();
      },
      { threshold: 0.1 }
    );
    if (heroCtaEl) stickyObs.observe(heroCtaEl);
    if (footerDownloadEl) stickyObs.observe(footerDownloadEl);
  }

  // ---------------------------------------------------------------------------
  // 2. One-Click Server Copy ([ irc.bdchat.com:6667 ])
  // ---------------------------------------------------------------------------
  const copyServerBtn = document.getElementById("copyServerBtn");
  const copyServerLabel = document.getElementById("copyServerLabel");
  let serverCopyResetTimer = null;

  copyServerBtn?.addEventListener("click", async () => {
    const addr = copyServerBtn.dataset.server || "irc.bdchat.com:6667";
    clearTimeout(serverCopyResetTimer);
    try {
      await navigator.clipboard.writeText(addr);
      copyServerBtn.classList.add("copied");
      if (copyServerLabel) copyServerLabel.textContent = "Copied!";
    } catch {
      if (copyServerLabel) copyServerLabel.textContent = "Copy Failed";
    }
    serverCopyResetTimer = setTimeout(() => {
      copyServerBtn.classList.remove("copied");
      if (copyServerLabel) copyServerLabel.textContent = "Copy";
    }, 1800);
  });

  // ---------------------------------------------------------------------------
  // 3. Procedural, Unscripted #bangladesh IRC Simulator (Fisher-Yates Shuffle Bag)
  // ---------------------------------------------------------------------------
  const simLog = document.getElementById("simLog");
  const simForm = document.getElementById("simForm");
  const simInput = document.getElementById("simInput");
  const simPortBadge = document.getElementById("simPortBadge");
  const replaySimBtn = document.getElementById("replaySimBtn");
  const liveToggleBtn = document.getElementById("liveToggleBtn");
  const liveToggleLabel = document.getElementById("liveToggleLabel");
  const whoisQuickChip = document.getElementById("whoisQuickChip");
  const switchTabs = Array.from(document.querySelectorAll(".switch-tab"));

  const DEFAULT_SIM_NICK = "Vill_User";

  const ROOM_MEMBERS = [
    "Nabil_DHK",
    "Tanjim",
    "Rafiul99",
    "Sadia_BD",
    "Tanvir_CTG",
    "Mehedi",
    "Arif_Sylhet",
    "Farhan_M",
    "Shuvo_X",
    "Nadia_99",
    "Rakib_BD",
    "Imran_DHK",
    "Zarin_K",
    "Sajid_4G",
    "Mahmud_X",
  ];

  const VISITOR_CLONES = ["SpamBot_41", "AdFlood_9", "LinkDrop_77", "Guest_8841", "CloneX_23"];

  let simNick = DEFAULT_SIM_NICK;
  let simHost = "~uid@BDCHAT-4A19F2C0.IP";
  let simPort = 6667;
  let simLatency = 28;
  let activeTab = "channel";
  let isLive = true;
  let activeRoomNicks = new Set(["@ViLLaiN", "@UDS_Radar", "+Nabil_DHK", "Tanjim", "Rafiul99", "Sadia_BD", "Tanvir_CTG", "Mehedi"]);
  let lastSpeaker = "Nabil_DHK";

  const buffers = {
    status: [],
    channel: [],
  };

  function generateSessionIdentity() {
    simNick = DEFAULT_SIM_NICK;
    simHost = `~uid@BDCHAT-${randomHex8()}.IP`;
    simPort = Math.random() < 0.75 ? 6667 : 7000;
    simLatency = randInt(19, 46);
    if (whoisQuickChip) {
      whoisQuickChip.dataset.cmd = `/whois ${simNick}`;
      whoisQuickChip.textContent = `/whois ${simNick}`;
    }
    if (simInput) {
      simInput.placeholder = `Type /help, /whois ${simNick}, /port or chat in #bangladesh...`;
    }
  }

  function pushLine(tabName, html) {
    const entry = `<span class="log-ts">[${nowHHMM()}]</span>${html}`;
    const list = buffers[tabName];
    list.push(entry);
    if (list.length > 120) list.shift();
    if (tabName === activeTab) {
      appendDomLine(entry);
    }
    if (tabName === "channel") {
      window.dispatchEvent(new CustomEvent("irc-ambient-hop", { detail: { isOp: html.includes("log-op") } }));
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
    const fragment = document.createDocumentFragment();
    for (const entryHtml of buffers[activeTab]) {
      const div = document.createElement("div");
      div.className = "log-line";
      div.innerHTML = entryHtml;
      fragment.appendChild(div);
    }
    simLog.appendChild(fragment);
    simLog.scrollTop = simLog.scrollHeight;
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

  function fmtMsg(nick, text, isOp = false) {
    if (!isOp) lastSpeaker = nick.replace(/^[@+]/, "");
    const cls = isOp ? "log-op" : "log-member";
    return `<span class="${cls}">&lt;${escapeHtml(nick)}&gt;</span> ${text}`;
  }

  // 16+ Procedural Multi-Turn Conversations & Protocol Events
  function buildScenarioPool() {
    const g = getDhakaGreeting();
    return [
      {
        id: "dhaka-greeting",
        steps: [
          { tab: "channel", html: () => fmtMsg("Nabil_DHK", escapeHtml(g.line)) },
          { tab: "channel", html: () => fmtMsg("Sadia_BD", escapeHtml(g.reply)) },
        ],
      },
      {
        id: "5g-handoff",
        steps: [
          { tab: "channel", html: () => fmtMsg("Arif_Sylhet", "Just switched from home Wi-Fi to GP 5G on the road — didn't even drop from #bangladesh.") },
          { tab: "channel", html: () => fmtMsg("@ViLLaiN", "ConnectivityManager handoff + ForegroundService keeps the Ktor socket alive seamlessly.", true) },
          { tab: "channel", html: () => fmtMsg("Tanjim", "Facts, older IRC apps always ghosted my nick on tower switches.") },
        ],
      },
      {
        id: "port-failover",
        steps: [
          { tab: "channel", html: () => fmtMsg("Tanvir_CTG", "My office Wi-Fi blocks 6667, how did ViLLaiN Irc connect so fast?") },
          { tab: "channel", html: () => fmtMsg("Rafiul99", "It auto-cycles 6667 → 7000 → 9000 on timeout. Zero manual port edits needed.") },
          { tab: "channel", html: () => fmtMsg("Tanvir_CTG", "Nice, landed right on port 7000 in like 2 seconds.") },
        ],
      },
      {
        id: "msl-scripts",
        steps: [
          { tab: "channel", html: () => fmtMsg("Mehedi", "Wait, does this actually load .mrc scripts from desktop mIRC?") },
          { tab: "channel", html: () => fmtMsg("@ViLLaiN", "Yep — SAF importer pulls .mrc / .ini / .spo straight into sandboxed storage with full alias &amp; timer support.", true) },
          { tab: "channel", html: () => fmtMsg("Mehedi", "Importing my old BDCHAT slap &amp; greet aliases tonight haha.") },
        ],
      },
      {
        id: "dcc-transfer",
        steps: [
          { tab: "channel", html: () => fmtMsg("Farhan_M", "Sent a 14 MB log archive to Shuvo_X over Passive DCC on Robi 4G.") },
          { tab: "channel", html: () => fmtMsg("Shuvo_X", "Got it cleanly in Downloads! CGNAT-safe reverse DCC actually works on mobile.") },
        ],
      },
      {
        id: "cricket-chat",
        steps: [
          { tab: "channel", html: () => fmtMsg("Rakib_BD", "Anyone watching the match? Need 34 off 24 balls right now.") },
          { tab: "channel", html: () => fmtMsg("Imran_DHK", "My stream is 20 seconds behind, no spoilers in #bangladesh pls 😂") },
          { tab: "channel", html: () => fmtMsg("Nadia_99", "Classic BD cricket heart attack incoming.") },
        ],
      },
      {
        id: "dhaka-traffic",
        steps: [
          { tab: "channel", html: () => fmtMsg("Zarin_K", "Stuck near Farmgate flyover for 40 mins, IRC is literally keeping me sane.") },
          { tab: "channel", html: () => fmtMsg("Sajid_4G", "At least IRC uses like 2 KB/min compared to scrolling video feeds.") },
        ],
      },
      {
        id: "late-night-adda",
        steps: [
          { tab: "channel", html: () => fmtMsg("Mahmud_X", "Nothing beats classic BDCHAT adda at night. Feels like 2008 mIRC days again.") },
          { tab: "channel", html: () => fmtMsg("Sadia_BD", "Except now it's matte OLED dark mode right in my pocket.") },
        ],
      },
      {
        id: "uds-clone-block",
        steps: [
          {
            tab: "channel",
            html: () => {
              const bot = pickRandom(VISITOR_CLONES);
              const hex = randomHex8();
              return `<span class="log-ok">* JOIN:</span> <span class="log-member">${escapeHtml(bot)}</span> (~x@BDCHAT-${hex}.IP) joined #bangladesh`;
            },
          },
          {
            tab: "channel",
            html: () => {
              const hex = randomHex8();
              return `<span class="log-op">&lt;@UDS_Radar&gt;</span> [BLOCK] Clone/invite burst detected (score 88/100) → <span class="log-warn">MODE #bangladesh +b *!*@BDCHAT-${hex}.IP</span> (30m)`;
            },
          },
          {
            tab: "channel",
            html: () => `<span class="log-quit">* KICK:</span> ${escapeHtml(pickRandom(VISITOR_CLONES))} was kicked by @UDS_Radar (Automated flood/ad defense)`,
          },
        ],
      },
      {
        id: "mode-voice",
        steps: [
          {
            tab: "channel",
            html: () => {
              const nick = pickRandom(ROOM_MEMBERS);
              activeRoomNicks.add(`+${nick}`);
              return `<span class="log-warn">* MODE:</span> @ViLLaiN sets mode <span class="log-ok">+v ${escapeHtml(nick)}</span> on #bangladesh`;
            },
          },
          { tab: "channel", html: () => fmtMsg("Rafiul99", "Welcome to the voiced crew!") },
        ],
      },
      {
        id: "ping-watchdog",
        steps: [
          {
            tab: "status",
            html: () => {
              const ms = randInt(19, 44);
              updateLatencyBadge(simPort, ms);
              return `<span class="log-warn">&lt;- PING :happy.bdchat.com</span> <span class="log-ok">→ PONG (${ms}ms)</span>`;
            },
          },
          {
            tab: "channel",
            html: () => `<span class="log-warn">* [Watchdog]</span> Keepalive PONG from happy.bdchat.com (${simLatency}ms on port ${simPort})`,
          },
        ],
      },
      {
        id: "join-quit-organic",
        steps: [
          {
            tab: "channel",
            html: () => {
              const nick = pickRandom(ROOM_MEMBERS);
              activeRoomNicks.add(nick);
              return `<span class="log-ok">* JOIN:</span> <span class="log-member">${escapeHtml(nick)}</span> (~uid@BDCHAT-${randomHex8()}.IP) joined #bangladesh`;
            },
          },
          {
            tab: "channel",
            html: () => {
              const qNick = `Guest_${randInt(100, 999)}`;
              return `<span class="log-quit">* QUIT:</span> ${escapeHtml(qNick)} (~m@BDCHAT-${randomHex8()}.IP) (Ping timeout: 180 seconds)`;
            },
          },
        ],
      },
      {
        id: "auto-updater-talk",
        steps: [
          { tab: "channel", html: () => fmtMsg("Nadia_99", `Just updated to ${escapeHtml(latestTag)} straight from Settings → About &amp; Update.`) },
          { tab: "channel", html: () => fmtMsg("Farhan_M", "Love that it verifies the signed APK and shows the exact GitHub changelog inside the dialog.") },
        ],
      },
      {
        id: "ctrl-k-colors",
        steps: [
          { tab: "channel", html: () => fmtMsg("Shuvo_X", "Even legacy Ctrl+K 99-color scripts render cleanly without breaking full-text search.") },
          { tab: "channel", html: () => fmtMsg("@ViLLaiN", "Room FTS4 indexes stripped plain text separately so colored lines stay 100% searchable.", true) },
        ],
      },
      {
        id: "nickserv-vault",
        steps: [
          { tab: "channel", html: () => fmtMsg("Imran_DHK", "Does Auto-Identify store NickServ passwords safely?") },
          { tab: "channel", html: () => fmtMsg("Nabil_DHK", "Hardware-backed Android Keystore CredentialVault + raw log masking on PASS/IDENTIFY.") },
        ],
      },
      {
        id: "doze-battery",
        steps: [
          { tab: "channel", html: () => fmtMsg("Sajid_4G", "Left ViLLaiN Irc running in background for 6 hours on Android 16 — barely touched 1% battery.") },
          { tab: "channel", html: () => fmtMsg("Mehedi", "Zero busy-polling! Event-driven logger + idle-aware PING watchdog makes a huge difference.") },
        ],
      },
    ];
  }

  let scenarioBag = [];
  let lastScenarioId = null;

  function refillScenarioBag() {
    const pool = buildScenarioPool();
    // Fisher-Yates shuffle
    for (let i = pool.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [pool[i], pool[j]] = [pool[j], pool[i]];
    }
    // Prevent immediate repeat across bag boundary
    if (pool.length > 1 && pool[pool.length - 1].id === lastScenarioId) {
      [pool[0], pool[pool.length - 1]] = [pool[pool.length - 1], pool[0]];
    }
    scenarioBag = pool;
  }

  function nextScenario() {
    if (scenarioBag.length === 0) refillScenarioBag();
    const item = scenarioBag.pop();
    lastScenarioId = item.id;
    return item;
  }

  let streamPausedForHidden = false;

  function runScenarioChain() {
    if (!isLive || document.hidden) return;
    const scenario = nextScenario();
    const steps = scenario.steps;

    let cumulative = 0;
    steps.forEach((step, idx) => {
      if (idx > 0) {
        cumulative += randInt(1100, 1800); // rapid follow-up inside multi-turn thread
      }
      trackTimer(
        simTimers,
        () => {
          if (!isLive || document.hidden) return;
          pushLine(step.tab, step.html());
        },
        cumulative
      );
    });

    // Human-like inter-event jitter: 1.5s–6.5s, with ~12% chance of a ~7s quiet lull
    const isQuietLull = Math.random() < 0.12;
    const nextGap = isQuietLull ? randInt(6600, 7400) : randInt(1500, 6500);
    trackTimer(simTimers, runScenarioChain, cumulative + nextGap);
  }

  document.addEventListener("visibilitychange", () => {
    if (document.hidden) {
      streamPausedForHidden = true;
      clearTimerRegistry(simTimers);
    } else if (streamPausedForHidden && isLive) {
      streamPausedForHidden = false;
      trackTimer(simTimers, runScenarioChain, randInt(1200, 2200));
    }
  });

  function playBootSequence() {
    clearTimerRegistry(simTimers);
    buffers.status = [];
    buffers.channel = [];
    scenarioBag = [];
    lastScenarioId = null;

    generateSessionIdentity();
    updateLatencyBadge(simPort, simLatency);
    renderActiveBuffer();

    const namesSample = ["@ViLLaiN", "@UDS_Radar", "+Nabil_DHK", "Sadia_BD", "Tanjim", "Rafiul99", "Tanvir_CTG", simNick];
    activeRoomNicks = new Set(namesSample);

    const bootSteps = [];
    if (simPort === 7000) {
      bootSteps.push([100, "status", `<span class="log-warn">* Connecting to irc.bdchat.com:6667 (BDCHAT)...</span>`]);
      bootSteps.push([100, "channel", `<span class="log-warn">* Connecting to irc.bdchat.com:6667 (BDCHAT)...</span>`]);
      bootSteps.push([540, "status", `<span class="log-quit">* Port 6667 timed out → auto-failing over to irc.bdchat.com:7000...</span>`]);
      bootSteps.push([540, "channel", `<span class="log-warn">* Port 6667 busy → switching to backup port 7000...</span>`]);
    } else {
      bootSteps.push([100, "status", `<span class="log-warn">* Connecting to irc.bdchat.com:6667 (BDCHAT)...</span>`]);
      bootSteps.push([100, "channel", `<span class="log-warn">* Connecting to irc.bdchat.com:6667 (BDCHAT)...</span>`]);
    }

    const offset = simPort === 7000 ? 450 : 0;
    bootSteps.push(
      [500 + offset, "status", `<span class="log-ok">* TCP socket established on port ${simPort} (ForegroundService: remoteMessaging)</span>`],
      [820 + offset, "status", `<span class="log-warn">&lt;- PING :happy.bdchat.com (pre-reg cookie)</span>`],
      [1040 + offset, "status", `<span class="log-ok">-&gt; PONG :happy.bdchat.com (${simLatency}ms)</span>`],
      [1380 + offset, "status", `<span class="log-ok">* 001 Welcome to the BDCHAT IRC Network, ${escapeHtml(simNick)}! (${escapeHtml(simHost)})</span>`],
      [1380 + offset, "channel", `<span class="log-ok">* 001 Welcome to BDCHAT, ${escapeHtml(simNick)}! (happy.bdchat.com:${simPort})</span>`],
      [1760 + offset, "channel", `<span class="log-ok">* JOIN: Auto-joining #bangladesh...</span>`],
      [2120 + offset, "status", `<span class="log-ok">* 353 ${escapeHtml(simNick)} = #bangladesh :${escapeHtml(namesSample.join(" "))}</span>`],
      [2180 + offset, "channel", `<span class="log-ok">* Now talking in #bangladesh (${namesSample.length} users • Topic: Official BDCHAT Room)</span>`],
      [
        2620 + offset,
        "channel",
        `<span class="log-op">&lt;@ViLLaiN&gt;</span> Welcome ${escapeHtml(simNick)}! Try <span class="log-warn">/help</span>, <span class="log-warn">/whois ${escapeHtml(simNick)}</span>, <span class="log-warn">/port</span>, or say hi below.`,
      ]
    );

    bootSteps.forEach(([ms, tab, html]) => {
      trackTimer(simTimers, () => pushLine(tab, html), ms);
    });

    trackTimer(simTimers, runScenarioChain, 3200 + offset);
  }

  liveToggleBtn?.addEventListener("click", () => {
    isLive = !isLive;
    liveToggleBtn.classList.toggle("paused", !isLive);
    liveToggleBtn.setAttribute("aria-pressed", String(isLive));
    if (liveToggleLabel) liveToggleLabel.textContent = isLive ? "LIVE" : "PAUSED";
    if (isLive) {
      trackTimer(simTimers, runScenarioChain, randInt(900, 1600));
    } else {
      clearTimerRegistry(simTimers);
    }
  });

  function generateVisitorReply(text) {
    const cleanNick = escapeHtml(simNick);
    const responder = Math.random() < 0.5 ? "@ViLLaiN" : lastSpeaker || "Nabil_DHK";
    const isOp = responder.startsWith("@");

    if (/\b(hi|hello|hey|salam|assalam|hlw|yo)\b/i.test(text)) {
      return fmtMsg(
        "@ViLLaiN",
        `Walaikum Assalam ${cleanNick}! Glad to see you in #bangladesh — grab ${escapeHtml(latestTag)} (${escapeHtml(latestSizeMb)}) to join live.`,
        true
      );
    }
    if (/\b(port|connect|timeout|6667|7000|9000|failover|server)\b/i.test(text)) {
      return fmtMsg(
        "@ViLLaiN",
        `${cleanNick}: BDCHAT auto-cycles 6667 → 7000 → 9000 whenever a carrier firewall blocks a port. Try <span class="log-warn">/port</span> to test live!`,
        true
      );
    }
    if (/\b(apk|version|download|update|install|release)\b/i.test(text)) {
      return fmtMsg(
        responder,
        `${cleanNick}: Latest signed build is ${escapeHtml(latestTag)} (${escapeHtml(latestSizeMb)}). Direct APK button is right next to this terminal.`,
        isOp
      );
    }
    if (/\b(script|msl|mrc|alias|dcc|radar|uds)\b/i.test(text)) {
      return fmtMsg(
        "@ViLLaiN",
        `${cleanNick}: ViLLaiN Irc runs native mSL scripts (.mrc/.ini), Passive DCC over CGNAT, and @UDS_Radar flood/clone defense.`,
        true
      );
    }
    const generalReplies = [
      `Haha true ${cleanNick}! #bangladesh is always active on BDCHAT.`,
      `Welcome to the room ${cleanNick} — how's the connection holding up on your end?`,
      `Good to have you here ${cleanNick}! Try /clonescan or /port to see the engine in action.`,
    ];
    return fmtMsg(responder, escapeHtml(pickRandom(generalReplies)), isOp);
  }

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
        const host = target.toLowerCase() === simNick.toLowerCase() ? simHost : `~uid@BDCHAT-${randomHex8()}.IP`;
        pushLine(activeTab, `<span class="log-warn">* [WHOIS]</span> ${escapeHtml(target)} (${escapeHtml(host)}) — ViLLaiN Irc Android`);
        pushLine(activeTab, `<span class="log-ok">* [WHOIS]</span> Channels: #bangladesh | Server: happy.bdchat.com:${simPort} | Latency: ${simLatency}ms`);
      } else if (cmd === "port") {
        const order = [6667, 7000, 9000];
        const nextPort = order[(order.indexOf(simPort) + 1) % order.length];
        pushLine("status", `<span class="log-warn">* Port ${simPort} failover → connecting irc.bdchat.com:${nextPort}...</span>`);
        pushLine("channel", `<span class="log-warn">* Port ${simPort} failover → switching to irc.bdchat.com:${nextPort}...</span>`);
        const nextMs = randInt(19, 43);
        updateLatencyBadge(nextPort, nextMs);
        trackTimer(
          simTimers,
          () => {
            pushLine("status", `<span class="log-ok">* Reconnected on irc.bdchat.com:${nextPort} (${nextMs}ms)</span>`);
            pushLine("channel", `<span class="log-ok">* Reconnected cleanly on port ${nextPort} — #bangladesh synced</span>`);
          },
          420
        );
      } else if (cmd === "clonescan") {
        pushLine("channel", `<span class="log-op">&lt;@UDS_Radar&gt;</span> Scanning ${activeRoomNicks.size} IAL hosts in #bangladesh...`);
        trackTimer(
          simTimers,
          () => {
            pushLine("channel", `<span class="log-ok">* [UDS] 0 clones detected across ${activeRoomNicks.size} users (IAL 100% synced)</span>`);
          },
          360
        );
      } else if (cmd === "nick" && args) {
        const old = simNick;
        simNick = args.split(/\s+/)[0].slice(0, 20);
        if (whoisQuickChip) {
          whoisQuickChip.dataset.cmd = `/whois ${simNick}`;
          whoisQuickChip.textContent = `/whois ${simNick}`;
        }
        if (simInput) {
          simInput.placeholder = `Type /help, /whois ${simNick}, /port or chat in #bangladesh...`;
        }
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
      trackTimer(
        simTimers,
        () => {
          pushLine("channel", generateVisitorReply(text));
        },
        randInt(520, 950)
      );
    }
  }

  function emitIrcPacketPulse(kind, commandText = "") {
    const demoEl = document.getElementById("demo");
    const rect = demoEl ? demoEl.getBoundingClientRect() : null;
    const originX = rect ? rect.left + rect.width * 0.5 : window.innerWidth * 0.72;
    const originY = rect ? rect.top + rect.height * 0.45 : window.innerHeight * 0.38;
    const tone = kind === "replay" || /^\/(port|clonescan)/i.test(commandText) ? "emerald" : "crimson";
    window.dispatchEvent(
      new CustomEvent("irc-packet", {
        detail: { kind, command: commandText, originX, originY, tone },
      })
    );
  }

  simForm?.addEventListener("submit", (e) => {
    e.preventDefault();
    if (!simInput) return;
    const val = simInput.value.trim();
    if (val) {
      handleSimCommand(val);
      emitIrcPacketPulse("command", val);
    }
    simInput.value = "";
  });

  document.querySelectorAll(".quick-cmds .cmd-chip").forEach((chip) => {
    chip.addEventListener("click", () => {
      const cmd = chip.getAttribute("data-cmd");
      if (cmd) {
        handleSimCommand(cmd);
        emitIrcPacketPulse("quick-cmd", cmd);
      }
    });
  });

  replaySimBtn?.addEventListener("click", () => {
    playBootSequence();
    emitIrcPacketPulse("replay", "/replay");
  });
  playBootSequence();

  // ---------------------------------------------------------------------------
  // 4. Smart Port Fallback Interactive Bento Widget
  // ---------------------------------------------------------------------------
  const simulateFailoverBtn = document.getElementById("simulateFailoverBtn");
  const portDemoStatus = document.getElementById("portDemoStatus");
  const portNodes = Array.from(document.querySelectorAll("#portStepper .port-node"));
  let failoverRunning = false;

  simulateFailoverBtn?.addEventListener("click", () => {
    if (failoverRunning || portNodes.length < 3 || !portDemoStatus) return;
    failoverRunning = true;
    simulateFailoverBtn.disabled = true;

    const resetNodes = () => portNodes.forEach((n) => n.classList.remove("active", "failed", "connected"));
    resetNodes();
    portNodes[0].classList.add("active");
    portDemoStatus.textContent = "Connecting to irc.bdchat.com:6667...";

    trackTimer(
      widgetTimers,
      () => {
        portNodes[0].classList.remove("active");
        portNodes[0].classList.add("failed");
        portNodes[1].classList.add("active");
        portDemoStatus.textContent = "Port 6667 timed out → trying 7000...";
      },
      850
    );

    trackTimer(
      widgetTimers,
      () => {
        portNodes[1].classList.remove("active");
        portNodes[1].classList.add("failed");
        portNodes[2].classList.add("active");
        portDemoStatus.textContent = "Port 7000 blocked → switching to 9000...";
      },
      1750
    );

    trackTimer(
      widgetTimers,
      () => {
        portNodes[2].classList.remove("active");
        portNodes[2].classList.add("connected");
        portDemoStatus.textContent = "✓ Connected on irc.bdchat.com:9000 (#bangladesh joined)";
        failoverRunning = false;
        simulateFailoverBtn.disabled = false;
      },
      2650
    );
  });

  // ---------------------------------------------------------------------------
  // 5. Interactive @UDS_Radar Defense Demo
  // ---------------------------------------------------------------------------
  const triggerUdsBtn = document.getElementById("triggerUdsBtn");
  const udsDemoBox = document.getElementById("udsDemoBox");
  const udsStatusLabel = document.getElementById("udsStatusLabel");
  const udsScoreValue = document.getElementById("udsScoreValue");
  const udsThreatBar = document.getElementById("udsThreatBar");
  const udsLogLine = document.getElementById("udsLogLine");
  const udsActionNote = document.getElementById("udsActionNote");
  let udsRunning = false;

  triggerUdsBtn?.addEventListener("click", () => {
    if (udsRunning || !udsDemoBox) return;
    udsRunning = true;
    triggerUdsBtn.disabled = true;
    window.dispatchEvent(
      new CustomEvent("irc-packet", {
        detail: { kind: "uds-trigger", command: "/uds", originX: window.innerWidth * 0.78, originY: window.innerHeight * 0.55, tone: "crimson" },
      })
    );
    const attackerHex = randomHex8();
    const attackerNick = pickRandom(VISITOR_CLONES);

    // Step 1: Burst Detected
    udsDemoBox.classList.remove("neutralized");
    udsDemoBox.classList.add("alert");
    if (udsStatusLabel) udsStatusLabel.textContent = "ALERT • Clone & Flood Burst";
    if (udsScoreValue) udsScoreValue.textContent = "68 / 100";
    if (udsThreatBar) udsThreatBar.style.width = "68%";
    if (udsLogLine) udsLogLine.textContent = `[UDS] 4 rapid lines + clone token BDCHAT-${attackerHex}.IP (${attackerNick})`;
    if (udsActionNote) udsActionNote.textContent = "Scoring threat vector...";

    // Step 2: Threshold Breached -> +b & KICK
    trackTimer(
      widgetTimers,
      () => {
        if (udsStatusLabel) udsStatusLabel.textContent = "MITIGATING • Auto-Banning";
        if (udsScoreValue) udsScoreValue.textContent = "94 / 100";
        if (udsThreatBar) udsThreatBar.style.width = "94%";
        if (udsLogLine) {
          udsLogLine.textContent = `MODE #bangladesh +b *!*@BDCHAT-${attackerHex}.IP | KICK ${attackerNick}`;
        }
        if (udsActionNote) udsActionNote.textContent = "Timed ban issued (30m)";
      },
      900
    );

    // Step 3: Neutralized
    trackTimer(
      widgetTimers,
      () => {
        udsDemoBox.classList.remove("alert");
        udsDemoBox.classList.add("neutralized");
        if (udsStatusLabel) udsStatusLabel.textContent = "NEUTRALIZED • Timed Ban Active";
        if (udsScoreValue) udsScoreValue.textContent = "08 / 100";
        if (udsThreatBar) udsThreatBar.style.width = "8%";
        if (udsLogLine) {
          udsLogLine.textContent = `✓ Blocked *!*@BDCHAT-${attackerHex}.IP • Auto-unban scheduled in 30m`;
        }
        if (udsActionNote) udsActionNote.textContent = "Channel #bangladesh secured";
        udsRunning = false;
        triggerUdsBtn.disabled = false;
      },
      2050
    );
  });

  // ---------------------------------------------------------------------------
  // 6. Interactive mIRC Formatting & Surface Playground
  // ---------------------------------------------------------------------------
  const fmtPreviewStage = document.getElementById("fmtPreviewStage");
  const fmtRawCode = document.getElementById("fmtRawCode");
  const fmtRenderedLine = document.getElementById("fmtRenderedLine");
  const fmtPresetBtns = Array.from(document.querySelectorAll(".fmt-presets .cmd-chip"));
  const surfaceBtns = Array.from(document.querySelectorAll(".surface-btn"));

  const FMT_PRESETS = {
    op: {
      raw: "^K04^B[@ViLLaiN]^B^K ^K00Welcome to ^U#bangladesh^U — BDCHAT Android ready.",
      html: `<span class="log-ts">[${nowHHMM()}]</span><span class="mirc-crimson mirc-bold">[@ViLLaiN]</span> <span class="mirc-white">Welcome to <span class="mirc-underline">#bangladesh</span> — BDCHAT Android ready.</span>`,
    },
    welcome: {
      raw: "^K03* 001 Connected^K to ^B^Uirc.bdchat.com:6667^U^B — Auto-joined ^K03#bangladesh^K",
      html: `<span class="log-ts">[${nowHHMM()}]</span><span class="mirc-emerald">* 001 Connected</span> to <span class="mirc-bold mirc-underline mirc-white">irc.bdchat.com:6667</span> — Auto-joined <span class="mirc-emerald mirc-bold">#bangladesh</span>`,
    },
    alert: {
      raw: "^K07^R[WATCHDOG]^R^K Port 6667 timeout → ^K03^BFailover 7000 OK^B^K (24ms)",
      html: `<span class="log-ts">[${nowHHMM()}]</span><span class="mirc-reverse-amber">[WATCHDOG]</span> <span class="mirc-amber">Port 6667 timeout</span> → <span class="mirc-emerald mirc-bold">Failover 7000 OK</span> <span class="mirc-muted">(24ms)</span>`,
    },
    rainbow: {
      raw: "^R^K04ViLLaiN^K^R ^K03mSL^K ^BEngine^B • ^K07^UActive^U^K • ^K04@UDS_Radar^K Armed",
      html: `<span class="log-ts">[${nowHHMM()}]</span><span class="mirc-reverse-crimson">ViLLaiN</span> <span class="mirc-emerald mirc-bold">mSL</span> <span class="mirc-bold mirc-white">Engine</span> • <span class="mirc-amber mirc-underline">Active</span> • <span class="mirc-crimson mirc-bold">@UDS_Radar</span> <span class="mirc-muted">Armed</span>`,
    },
  };

  function renderFmtPreset(key) {
    const preset = FMT_PRESETS[key] || FMT_PRESETS.op;
    fmtPresetBtns.forEach((btn) => btn.classList.toggle("active", btn.dataset.fmt === key));
    if (fmtRawCode) fmtRawCode.textContent = preset.raw;
    if (fmtRenderedLine) fmtRenderedLine.innerHTML = preset.html;
  }

  fmtPresetBtns.forEach((btn) => {
    btn.addEventListener("click", () => renderFmtPreset(btn.dataset.fmt || "op"));
  });

  surfaceBtns.forEach((btn) => {
    btn.addEventListener("click", () => {
      const mode = btn.dataset.surface === "slate" ? "slate" : "oled";
      surfaceBtns.forEach((b) => {
        const active = b.dataset.surface === mode;
        b.classList.toggle("active", active);
        b.setAttribute("aria-pressed", String(active));
      });
      if (fmtPreviewStage) {
        fmtPreviewStage.classList.toggle("surface-oled", mode === "oled");
        fmtPreviewStage.classList.toggle("surface-slate", mode === "slate");
      }
    });
  });

  renderFmtPreset("op");

  // ---------------------------------------------------------------------------
  // 7. Device-Aware Interactive 3-Step Install Guide
  // ---------------------------------------------------------------------------
  const DEVICE_GUIDES = {
    stock: {
      label: "Stock Android / Pixel",
      step2Desc:
        'Open <strong>Settings → Apps → Special app access → Install unknown apps</strong>, select <strong>Chrome</strong> (or <strong>Files</strong>), toggle <strong>Allow from this source</strong>, then tap <strong>Install</strong>.',
      step2Mockup: () => `<div style="color:var(--amber);font-weight:700;margin-bottom:6px;">[Stock Android / Pixel]</div>
        <div>Settings &rarr; Apps &rarr; Special app access</div>
        <div>Install unknown apps &rarr; Chrome</div>
        <div style="color:var(--emerald);margin-top:6px;">[●] Allow from this source</div>
        <div style="color:var(--muted);margin-top:8px;">One-time check (Android 9–17). Future in-app updates work automatically.</div>`,
    },
    oneplus: {
      label: "OnePlus (OxygenOS)",
      step2Desc:
        'Open <strong>Settings → Apps → Special app access → Install unknown apps</strong> (or tap <strong>Settings</strong> on the browser prompt), choose <strong>Chrome / My Files</strong>, and enable <strong>Allow from this source</strong>.',
      step2Mockup: () => `<div style="color:var(--amber);font-weight:700;margin-bottom:6px;">[OnePlus • OxygenOS]</div>
        <div>Settings &rarr; Apps &rarr; Special app access</div>
        <div>Install unknown apps &rarr; Chrome / My Files</div>
        <div style="color:var(--emerald);margin-top:6px;">[●] Allow from this source</div>
        <div style="color:var(--muted);margin-top:8px;">Tip: Keep ViLLaiN Irc unrestricted in Battery Optimization for 24/7 IRC.</div>`,
    },
    samsung: {
      label: "Samsung (One UI)",
      step2Desc:
        'Open <strong>Settings → Apps → ⋮ (Top-Right) → Special access → Install unknown apps</strong>, enable <strong>Samsung Internet / Chrome / My Files</strong>, and tap <strong>Install</strong>. (If Auto Blocker is enabled, allow signed APK install.)',
      step2Mockup: () => `<div style="color:var(--amber);font-weight:700;margin-bottom:6px;">[Samsung • One UI]</div>
        <div>Settings &rarr; Apps &rarr; ⋮ &rarr; Special access</div>
        <div>Install unknown apps &rarr; My Files / Chrome</div>
        <div style="color:var(--emerald);margin-top:6px;">[●] Allowed</div>
        <div style="color:var(--muted);margin-top:8px;">Note: Turn off Auto Blocker temporarily if One UI blocks sideloaded APKs.</div>`,
    },
  };

  let currentStep = 0;
  let currentDevice = "stock";
  const stepTabs = Array.from(document.querySelectorAll(".step-tab"));
  const deviceTabs = Array.from(document.querySelectorAll(".device-tab"));
  const stepTitle = document.getElementById("stepTitle");
  const stepDesc = document.getElementById("stepDesc");
  const stepMockup = document.getElementById("stepMockup");
  const prevStepBtn = document.getElementById("prevStepBtn");
  const nextStepBtn = document.getElementById("nextStepBtn");

  function getInstallSteps() {
    const dev = DEVICE_GUIDES[currentDevice] || DEVICE_GUIDES.stock;
    return [
      {
        title: "1. Download the Signed Release APK",
        desc: `Tap the Download APK button on this page (or scan the QR code from your phone). The signed <code>ViLLaiN-Irc-${escapeHtml(latestTag)}-release.apk</code> (${escapeHtml(latestSizeMb)}) saves directly to your Android Downloads folder.`,
        mockup: () => `<div style="color:var(--crimson-hover);font-weight:700;margin-bottom:6px;">[Chrome / Files • ${escapeHtml(dev.label)}]</div>
          <div>Downloading ViLLaiN-Irc-${escapeHtml(latestTag)}-release.apk</div>
          <div style="color:var(--emerald);margin-top:4px;">✓ ${escapeHtml(latestSizeMb)} &bull; Signed &amp; apksigner Verified</div>
          <div style="color:var(--muted);margin-top:8px;">Tap the download notification to launch Android Package Installer.</div>`,
      },
      {
        title: `2. Allow "Install Unknown Apps" (${dev.label})`,
        desc: dev.step2Desc,
        mockup: dev.step2Mockup,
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
  }

  function renderInstallStep(idx) {
    const steps = getInstallSteps();
    currentStep = (idx + steps.length) % steps.length;
    const data = steps[currentStep];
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
  deviceTabs.forEach((tab) => {
    tab.addEventListener("click", () => {
      currentDevice = tab.dataset.device || "stock";
      deviceTabs.forEach((t) => {
        const active = t.dataset.device === currentDevice;
        t.classList.toggle("active", active);
        t.setAttribute("aria-selected", String(active));
      });
      renderInstallStep(currentStep);
    });
  });
  prevStepBtn?.addEventListener("click", () => renderInstallStep(currentStep - 1));
  nextStepBtn?.addEventListener("click", () => renderInstallStep(currentStep + 1));
  renderInstallStep(0);

  // ---------------------------------------------------------------------------
  // 7b. Interactive First-Time Setup Inside ViLLaiN Irc & Quick Copy Commands
  // ---------------------------------------------------------------------------
  const IN_APP_SETUP_STEPS = [
    {
      title: "1. Set Your Nickname & Identity",
      desc: `Open the side navigation drawer (<strong>☰</strong>) &rarr; tap <strong>Settings</strong> &rarr; <strong>Connection &amp; Network</strong> &rarr; <strong>Default Identity</strong>. Edit <code>Nickname</code>, <code>Alt Nickname</code>, <code>Ident / Username</code>, and <code>Real Name</code>. To customize your disconnect text, open <strong>Settings &rarr; Message &amp; History &rarr; Quit Message</strong>. Or change live anytime with <code>/nick YourNewNick</code>.`,
      mockup: () => `<div style="color:var(--crimson-hover);font-weight:700;margin-bottom:6px;">[Drawer ☰ &rarr; Settings &rarr; Connection &amp; Network]</div>
        <div>&bull; Default Identity</div>
        <div style="color:var(--text-soft);margin-top:4px;">Nickname: Vill_User</div>
        <div style="color:var(--text-soft);">Alt Nickname: Vill_user2</div>
        <div style="color:var(--text-soft);">Ident / Username: Vill_User &bull; Real Name</div>
        <div style="color:var(--emerald);margin-top:6px;">✓ Live command: /nick YourNewNick</div>`,
    },
    {
      title: "2. Add & Connect to a Server (e.g. BDCHAT)",
      desc: `Go to <strong>Settings &rarr; Connection &amp; Network &rarr; Manage Servers &amp; Networks</strong>. Edit the pre-loaded <strong>BDCHAT</strong> profile or tap <strong>Add</strong> (<strong>Add IRC Server</strong>) with Host <code>irc.bdchat.com</code> and Port <code>6667</code> (auto-failover <code>6667 &rarr; 7000 &rarr; 9000</code>, or toggle <strong>Use TLS/SSL</strong> for <code>6697</code>). Return to the side drawer and tap <strong>Join</strong> next to your network.`,
      mockup: () => `<div style="color:var(--crimson-hover);font-weight:700;margin-bottom:6px;">[Settings &rarr; Manage Servers &amp; Networks]</div>
        <div>Network: BDCHAT &bull; Host: irc.bdchat.com</div>
        <div>Port: 6667 (auto-fallback 7000 / 9000)</div>
        <div style="color:var(--amber);margin-top:4px;">[ ] Use TLS/SSL &bull; [●] Auto-Connect on Startup</div>
        <div style="color:var(--emerald);margin-top:6px;">✓ Side Drawer &rarr; Tap "Join" to connect ("Drop" to disconnect)</div>`,
    },
    {
      title: "3. Join Channels & Auto-Identify (NickServ / SASL)",
      desc: `Inside <strong>Edit IRC Server</strong>, enter rooms under <strong>Auto-Join Channels</strong> (e.g. <code>#bangladesh, #friends, #vip secretkey</code>) or use <strong>Quick add #channel [key]</strong>. Toggle <strong>Auto-Identify on Connect</strong> to pick <strong>NickServ Identify</strong> or <strong>IRCv3 SASL</strong> — passwords are stored in Android Keystore <code>CredentialVault</code> and masked in logs.`,
      mockup: () => `<div style="color:var(--crimson-hover);font-weight:700;margin-bottom:6px;">[Edit IRC Server &rarr; Auto-Join &amp; Auto-Identify]</div>
        <div>Auto-Join Channels: #bangladesh</div>
        <div style="color:var(--amber);margin-top:4px;">[●] Auto-Identify on Connect (NickServ / IRCv3 SASL)</div>
        <div style="color:var(--text-soft);">Password: •••••••• (Android Keystore encrypted)</div>
        <div style="color:var(--emerald);margin-top:6px;">✓ Or join manually anytime: /join #bangladesh</div>`,
    },
  ];

  let currentSetupStep = 0;
  const setupTabs = Array.from(document.querySelectorAll(".setup-tab"));
  const setupTitle = document.getElementById("setupTitle");
  const setupDesc = document.getElementById("setupDesc");
  const setupMockup = document.getElementById("setupMockup");
  const prevSetupBtn = document.getElementById("prevSetupBtn");
  const nextSetupBtn = document.getElementById("nextSetupBtn");

  function renderSetupStep(idx) {
    currentSetupStep = (idx + IN_APP_SETUP_STEPS.length) % IN_APP_SETUP_STEPS.length;
    const data = IN_APP_SETUP_STEPS[currentSetupStep];
    setupTabs.forEach((tab, i) => {
      const active = i === currentSetupStep;
      tab.classList.toggle("active", active);
      tab.setAttribute("aria-selected", String(active));
    });
    if (setupTitle) setupTitle.textContent = data.title;
    if (setupDesc) setupDesc.innerHTML = data.desc;
    if (setupMockup) setupMockup.innerHTML = data.mockup();
  }

  setupTabs.forEach((tab) => {
    tab.addEventListener("click", () => renderSetupStep(Number(tab.dataset.setup)));
  });
  prevSetupBtn?.addEventListener("click", () => renderSetupStep(currentSetupStep - 1));
  nextSetupBtn?.addEventListener("click", () => renderSetupStep(currentSetupStep + 1));
  renderSetupStep(0);

  document.querySelectorAll(".copy-cmd-chip").forEach((chip) => {
    chip.addEventListener("click", async () => {
      const snippet = chip.getAttribute("data-copy");
      const badge = chip.querySelector(".copy-chip-state");
      if (!snippet) return;
      try {
        await navigator.clipboard.writeText(snippet);
        chip.classList.add("copied");
        if (badge) badge.textContent = "Copied!";
      } catch {
        if (badge) badge.textContent = "Failed";
      }
      trackTimer(
        widgetTimers,
        () => {
          chip.classList.remove("copied");
          if (badge) badge.textContent = "Copy";
        },
        1800
      );
    });
  });

  // ---------------------------------------------------------------------------
  // 8. QR Code Modal
  // ---------------------------------------------------------------------------
  const qrModal = document.getElementById("qrModal");
  const openQrBtn = document.getElementById("openQrBtn");
  const closeQrBtn = document.getElementById("closeQrBtn");
  const qrImage = document.getElementById("qrImage");
  const qrUrlLabel = document.getElementById("qrUrlLabel");
  const qrDirectBtn = document.getElementById("qrDirectBtn");
  const copyQrLinkBtn = document.getElementById("copyQrLinkBtn");

  let qrFallbackEl = null;
  function ensureQrFallbackEl() {
    if (qrFallbackEl || !qrImage?.parentElement) return qrFallbackEl;
    const el = document.createElement("div");
    el.className = "qr-fallback";
    el.style.cssText =
      "display:none;width:200px;height:200px;align-items:center;justify-content:center;text-align:center;padding:16px;font-size:0.82rem;color:#333;font-weight:600;";
    el.textContent = "QR preview unavailable. Use Copy APK Link or Open Link below.";
    qrImage.parentElement.appendChild(el);
    qrFallbackEl = el;
    return el;
  }

  function showQrFallback() {
    if (qrImage) qrImage.style.display = "none";
    const fb = ensureQrFallbackEl();
    if (fb) fb.style.display = "flex";
  }

  if (qrImage) {
    qrImage.onerror = showQrFallback;
    qrImage.onload = () => {
      qrImage.style.display = "";
      if (qrFallbackEl) qrFallbackEl.style.display = "none";
    };
  }

  function updateQrModal(url) {
    const target = safeHttpsUrl(url, RELEASES_PAGE);
    if (qrImage) {
      const qrSrc = safeHttpsUrl(
        `https://api.qrserver.com/v1/create-qr-code/?size=280x280&qzone=2&ecc=M&data=${encodeURIComponent(target)}`,
        ""
      );
      if (qrSrc) {
        qrImage.style.display = "";
        if (qrFallbackEl) qrFallbackEl.style.display = "none";
        qrImage.src = qrSrc;
      } else {
        showQrFallback();
      }
    }
    if (qrUrlLabel) qrUrlLabel.textContent = target;
    if (qrDirectBtn) qrDirectBtn.href = target;
  }

  function setQrOpen(open) {
    if (!qrModal) return;
    qrModal.classList.toggle("open", open);
    if (open) {
      updateQrModal(latestApkUrl);
      closeQrBtn?.focus();
    } else {
      openQrBtn?.focus();
    }
  }

  openQrBtn?.addEventListener("click", () => setQrOpen(true));
  closeQrBtn?.addEventListener("click", () => setQrOpen(false));
  qrModal?.addEventListener("click", (e) => {
    if (e.target === qrModal) setQrOpen(false);
  });
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && qrModal?.classList.contains("open")) setQrOpen(false);
  });

  let qrCopyResetTimer = null;
  copyQrLinkBtn?.addEventListener("click", async () => {
    clearTimeout(qrCopyResetTimer);
    try {
      await navigator.clipboard.writeText(latestApkUrl);
      copyQrLinkBtn.textContent = "Copied!";
    } catch {
      copyQrLinkBtn.textContent = "Copy Failed";
    }
    qrCopyResetTimer = setTimeout(() => {
      copyQrLinkBtn.textContent = "Copy APK Link";
    }, 1800);
  });

  // ---------------------------------------------------------------------------
  // 9. Markdown-to-Safe-HTML Renderer & Cumulative GitHub Releases Fetcher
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
        if (inList) {
          html += "</ul>";
          inList = false;
        }
        continue;
      }
      if (line.startsWith("### ") || line.startsWith("## ")) {
        if (inList) {
          html += "</ul>";
          inList = false;
        }
        html += `<h4>${inlineFmt(line.replace(/^#{2,3}\s+/, ""))}</h4>`;
      } else if (line.startsWith("- ") || line.startsWith("* ")) {
        if (!inList) {
          html += "<ul>";
          inList = true;
        }
        html += `<li>${inlineFmt(line.slice(2))}</li>`;
      } else {
        if (inList) {
          html += "</ul>";
          inList = false;
        }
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
    latestTag = latest.tag_name || "v1.2.0";
    const safeLatestAssetUrl = safeHttpsUrl(latestApk?.browser_download_url, "");
    const safeLatestPageUrl = safeHttpsUrl(latest.html_url, RELEASES_PAGE);
    latestApkUrl = safeLatestAssetUrl || safeLatestPageUrl;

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

    latestSizeMb = latestApk?.size ? `${(latestApk.size / (1024 * 1024)).toFixed(2)} MB` : "2.41 MB";
    latestTotalDownloads = totalDownloads;
    hasLiveTotalCount = true;

    const navPill = document.getElementById("navVersionPill");
    const navBtn = document.getElementById("navDownloadBtn");
    const heroBtn = document.getElementById("heroDownloadBtn");
    const heroLabel = document.getElementById("heroDownloadLabel");
    const statVersion = document.getElementById("statVersion");
    const statSize = document.getElementById("statSize");
    const statLatest = document.getElementById("statLatestDownloads");
    const changelogTotal = document.getElementById("changelogTotalDownloads");
    const bannerTitle = document.getElementById("bannerReleaseTitle");
    const bannerSub = document.getElementById("bannerReleaseSub");
    const bannerBtn = document.getElementById("bannerDownloadBtn");
    const footerBtn = document.getElementById("footerDownloadBtn");
    const mobileStickyBtn = document.getElementById("mobileStickyDownloadBtn");
    const mobileStickyMeta = document.getElementById("mobileStickyMeta");

    if (navPill) navPill.textContent = latestTag;
    if (statTotalEl) {
      statTotalEl.dataset.countTarget = String(totalDownloads);
      if (statsRevealed) {
        animateTotalDownloads(totalDownloads);
      } else {
        statTotalEl.textContent = totalDownloads.toLocaleString();
      }
    }
    if (statVersion) statVersion.textContent = latestTag;
    if (statSize) statSize.textContent = latestSizeMb;
    if (statLatest) statLatest.textContent = `${latestDownloads.toLocaleString()} DLs`;
    if (changelogTotal) changelogTotal.textContent = `Total Downloads: ${totalDownloads.toLocaleString()}`;
    if (heroLabel) heroLabel.textContent = `Download APK (${latestTag})`;
    if (mobileStickyMeta) mobileStickyMeta.textContent = `${latestTag} • ${latestSizeMb} • Signed APK`;

    [navBtn, heroBtn, bannerBtn, footerBtn, mobileStickyBtn].forEach((el) => {
      if (!el) return;
      el.href = latestApkUrl;
      if (latestApk?.name && safeLatestAssetUrl) {
        el.setAttribute("download", latestApk.name);
      } else {
        el.removeAttribute("download");
      }
    });

    if (bannerTitle) bannerTitle.textContent = latest.name || `ViLLaiN Irc ${latestTag}`;
    if (bannerSub) {
      const dateStr = formatDate(latest.published_at);
      bannerSub.textContent = `${latestSizeMb} • ${latestDownloads.toLocaleString()} downloads • Released ${dateStr || "Recently"} • Signed & Verified`;
    }

    renderInstallStep(currentStep);

    // Render Expandable Accordion (batched with DocumentFragment)
    const accordion = document.getElementById("releasesAccordion");
    if (!accordion) return;
    accordion.innerHTML = "";
    const fragment = document.createDocumentFragment();

    releases.forEach((rel, index) => {
      const apk = findApkAsset(rel);
      const safeApkUrl = safeHttpsUrl(apk?.browser_download_url, "");
      const safeReleaseUrl = safeHttpsUrl(rel.html_url, RELEASES_PAGE);
      const dateStr = formatDate(rel.published_at);
      const sizeStr = apk?.size ? `${(apk.size / (1024 * 1024)).toFixed(2)} MB` : "";
      const dlStr = typeof apk?.download_count === "number" ? `${apk.download_count.toLocaleString()} DLs` : "";
      const item = document.createElement("div");
      item.className = index === 0 ? "acc-item open reveal" : "acc-item reveal";
      item.dataset.revealIndex = String(Math.min(index + 1, 6));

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
              safeApkUrl && apk?.name
                ? `<a class="btn btn-primary btn-sm" href="${escapeHtml(safeApkUrl)}" download="${escapeHtml(apk.name)}">Download ${escapeHtml(apk.name)}</a>`
                : ""
            }
            <a class="btn btn-secondary btn-sm" href="${escapeHtml(safeReleaseUrl)}" target="_blank" rel="noopener noreferrer">View on GitHub</a>
          </div>
        </div>
      `;

      const headerBtn = item.querySelector(".acc-header");
      headerBtn?.addEventListener("click", () => {
        const isOpen = item.classList.toggle("open");
        headerBtn.setAttribute("aria-expanded", String(isOpen));
      });

      fragment.appendChild(item);
    });

    accordion.appendChild(fragment);
    registerReveals(accordion);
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

  // ---------------------------------------------------------------------------
  // 10. Advanced Interactive IRC Relay Constellation & Packet Mesh (<canvas>)
  // ---------------------------------------------------------------------------
  const meshCleanup = (() => {
    const canvas = document.getElementById("ircMeshCanvas");
    if (!canvas) return () => {};
    const ctx = canvas.getContext("2d");
    if (!ctx) return () => {};

    const motionQuery = window.matchMedia("(prefers-reduced-motion: reduce)");
    let reducedMotion = motionQuery.matches;

    const HUB_LABELS = [":6667", ":7000", ":9000", "@UDS", "#BD", "SASL", "DCC", "PING"];
    const CONNECT_DIST = 165;
    const CURSOR_RADIUS = 195;
    const ATTRACT_STRENGTH = 0.018;

    let width = window.innerWidth;
    let height = window.innerHeight;
    let dpr = Math.min(window.devicePixelRatio || 1, 2);
    let nodes = [];
    let pulses = [];
    let packets = [];
    let floatTags = [];
    let rafId = null;
    let resizeTimer = null;
    let frameTick = 0;
    let smoothScrollY = window.scrollY || 0;
    let lastAmbientHopAt = 0;

    const pointer = { x: -9999, y: -9999, active: false };

    function desiredNodeCount() {
      return width < 768 ? 36 : 58;
    }

    function createNodes() {
      const count = desiredNodeCount();
      nodes = Array.from({ length: count }, (_, idx) => {
        const isHub = idx < 8;
        const isCrimson = isHub || idx % 5 === 0;
        const depth = isHub ? 0.95 + Math.random() * 0.2 : 0.55 + Math.random() * 0.6;
        const speed = (0.14 + Math.random() * 0.22) * depth;
        const angle = Math.random() * Math.PI * 2;
        return {
          x: Math.random() * width,
          y: Math.random() * height,
          vx: Math.cos(angle) * speed,
          vy: Math.sin(angle) * speed,
          baseVx: Math.cos(angle) * speed,
          baseVy: Math.sin(angle) * speed,
          depth,
          r: isHub ? 2.8 : isCrimson ? 2.0 : 1.45 * depth,
          isHub,
          isCrimson,
          phase: Math.random() * Math.PI * 2,
          hubLabel: isHub ? HUB_LABELS[idx % HUB_LABELS.length] : null,
          energy: 0,
          energyTone: "crimson",
        };
      });
    }

    function nodeScreenY(n) {
      const parallax = (smoothScrollY * 0.09 * n.depth) % (height + 40);
      let sy = n.y - parallax;
      while (sy < -20) sy += height + 40;
      while (sy > height + 20) sy -= height + 40;
      return sy;
    }

    function spawnPacketBetween(a, b, tone = "crimson", speed = 0.032) {
      if (reducedMotion || packets.length >= 28) return;
      packets.push({
        from: a,
        to: b,
        t: 0,
        speed: speed + Math.random() * 0.018,
        tone,
      });
    }

    function spawnAmbientPacket(tone = "crimson") {
      if (reducedMotion || nodes.length < 2 || packets.length >= 26) return;
      const start = nodes[Math.floor(Math.random() * nodes.length)];
      const syA = nodeScreenY(start);
      let best = null;
      let bestDist = CONNECT_DIST * CONNECT_DIST;
      for (const cand of nodes) {
        if (cand === start) continue;
        const dx = cand.x - start.x;
        const dy = nodeScreenY(cand) - syA;
        const dSq = dx * dx + dy * dy;
        if (dSq < bestDist && dSq > 900) {
          bestDist = dSq;
          best = cand;
        }
      }
      if (best) {
        start.energy = Math.max(start.energy, 0.55);
        start.energyTone = tone;
        spawnPacketBetween(start, best, tone, 0.028);
      }
    }

    function spawnPacketBurstNear(x, y, tone = "crimson", count = 8) {
      if (reducedMotion || nodes.length < 2) return;
      const ranked = nodes
        .map((n) => {
          const dx = n.x - x;
          const dy = nodeScreenY(n) - y;
          return { n, dSq: dx * dx + dy * dy };
        })
        .sort((a, b) => a.dSq - b.dSq)
        .slice(0, Math.min(count, nodes.length));

      for (let i = 0; i < ranked.length; i++) {
        const src = ranked[i].n;
        src.energy = 1.0;
        src.energyTone = tone;
        const syA = nodeScreenY(src);
        for (const cand of nodes) {
          if (cand === src) continue;
          const dx = cand.x - src.x;
          const dy = nodeScreenY(cand) - syA;
          if (dx * dx + dy * dy < CONNECT_DIST * CONNECT_DIST) {
            spawnPacketBetween(src, cand, tone, 0.042);
            break;
          }
        }
      }
    }

    function spawnFloatTag(x, y, text, tone = "emerald") {
      if (reducedMotion) return;
      if (floatTags.length >= 5) floatTags.shift();
      floatTags.push({
        x,
        y: y - 10,
        vy: -0.45,
        text,
        tone,
        alpha: 0.78,
      });
    }

    function resizeCanvas() {
      width = window.innerWidth;
      height = window.innerHeight;
      dpr = Math.min(window.devicePixelRatio || 1, 2);
      canvas.width = Math.floor(width * dpr);
      canvas.height = Math.floor(height * dpr);
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

      const targetCount = desiredNodeCount();
      if (nodes.length !== targetCount) {
        createNodes();
      } else {
        for (const n of nodes) {
          if (n.x > width) n.x = Math.random() * width;
          if (n.y > height) n.y = Math.random() * height;
        }
      }
      if (reducedMotion) renderFrame(false);
    }

    function spawnPulse(x, y, tone = "crimson", maxRadius = 240, speed = 4.6, dualRing = true, shockForce = 0.9) {
      if (pulses.length > 8) pulses.shift();
      pulses.push({
        x,
        y,
        r: 6,
        maxR: maxRadius,
        speed,
        alpha: 0.54,
        tone,
        dualRing,
        shockForce,
      });
      if (reducedMotion) {
        renderFrame(false);
      } else if (!rafId && !document.hidden) {
        rafId = requestAnimationFrame(loop);
      }
    }

    function toneToRgb(tone) {
      if (tone === "emerald") return "34, 197, 94";
      if (tone === "amber") return "245, 158, 11";
      return "225, 29, 72";
    }

    function renderFrame(stepPhysics) {
      frameTick++;
      smoothScrollY += ((window.scrollY || 0) - smoothScrollY) * 0.14;
      ctx.clearRect(0, 0, width, height);

      if (stepPhysics && frameTick % 26 === 0 && packets.length < 14) {
        const roll = Math.random();
        const tone = roll < 0.55 ? "crimson" : roll < 0.85 ? "emerald" : "amber";
        spawnAmbientPacket(tone);
      }

      // 1. Advance & draw expanding radar PING / IRC-packet pulse rings
      for (let i = pulses.length - 1; i >= 0; i--) {
        const p = pulses[i];
        if (stepPhysics) {
          p.r += p.speed;
          p.alpha = Math.max(0, 0.52 * (1 - p.r / p.maxR));
        }
        if (p.r >= p.maxR || p.alpha <= 0.008) {
          pulses.splice(i, 1);
          continue;
        }

        const primaryRgb = toneToRgb(p.tone);
        const secondaryRgb = p.tone === "emerald" ? "225, 29, 72" : "34, 197, 94";

        ctx.beginPath();
        ctx.arc(p.x, p.y, p.r, 0, Math.PI * 2);
        ctx.strokeStyle = `rgba(${primaryRgb}, ${p.alpha.toFixed(3)})`;
        ctx.lineWidth = 1.35;
        ctx.stroke();

        if (p.dualRing && p.r > 20) {
          ctx.beginPath();
          ctx.arc(p.x, p.y, p.r * 0.7, 0, Math.PI * 2);
          ctx.strokeStyle = `rgba(${secondaryRgb}, ${(p.alpha * 0.58).toFixed(3)})`;
          ctx.lineWidth = 0.9;
          ctx.stroke();
        }
      }

      // 2. Update node positions, cursor magnetism & shockwave ripples
      for (const n of nodes) {
        const sy = nodeScreenY(n);
        if (stepPhysics) {
          if (pointer.active) {
            const dx = pointer.x - n.x;
            const dy = pointer.y - sy;
            const distSq = dx * dx + dy * dy;
            if (distSq > 20 && distSq < CURSOR_RADIUS * CURSOR_RADIUS) {
              const dist = Math.sqrt(distSq);
              const pull = (1 - dist / CURSOR_RADIUS) * ATTRACT_STRENGTH * n.depth;
              n.vx += (dx / dist) * pull;
              n.vy += (dy / dist) * pull;
            }
          }

          n.energy *= 0.945;
          for (const p of pulses) {
            const dx = n.x - p.x;
            const dy = sy - p.y;
            const dist = Math.sqrt(dx * dx + dy * dy);
            if (Math.abs(dist - p.r) < 30 && dist > 1) {
              n.energy = Math.max(n.energy, 0.95);
              n.energyTone = p.tone;
              if (p.shockForce > 0) {
                const kick = 0.14 * p.shockForce * n.depth;
                n.vx += (dx / dist) * kick;
                n.vy += (dy / dist) * kick;
              }
            }
          }

          // Gently spring back toward resting drift velocity
          n.vx += (n.baseVx - n.vx) * 0.03;
          n.vy += (n.baseVy - n.vy) * 0.03;
          n.x += n.vx;
          n.y += n.vy;

          if (n.x < -16) n.x = width + 16;
          else if (n.x > width + 16) n.x = -16;
          if (n.y < -16) n.y = height + 16;
          else if (n.y > height + 16) n.y = -16;
        }
      }

      // 3. Draw connecting lines between nearby nodes
      const connectSq = CONNECT_DIST * CONNECT_DIST;
      const cursorSq = CURSOR_RADIUS * CURSOR_RADIUS;

      for (let i = 0; i < nodes.length; i++) {
        const a = nodes[i];
        const ay = nodeScreenY(a);
        const aCursorSq = pointer.active
          ? (a.x - pointer.x) * (a.x - pointer.x) + (ay - pointer.y) * (ay - pointer.y)
          : Infinity;
        const aNearCursor = aCursorSq < cursorSq;

        for (let j = i + 1; j < nodes.length; j++) {
          const b = nodes[j];
          const by = nodeScreenY(b);
          const dx = a.x - b.x;
          const dy = ay - by;
          const dSq = dx * dx + dy * dy;
          if (dSq > connectSq) continue;

          const ratio = 1 - Math.sqrt(dSq) / CONNECT_DIST;
          const bNearCursor =
            pointer.active &&
            (b.x - pointer.x) * (b.x - pointer.x) + (by - pointer.y) * (by - pointer.y) < cursorSq;
          const pulseBoost = Math.max(a.energy, b.energy);

          ctx.beginPath();
          ctx.moveTo(a.x, ay);
          ctx.lineTo(b.x, by);

          if (aNearCursor && bNearCursor) {
            ctx.strokeStyle = `rgba(225, 29, 72, ${(0.52 * ratio).toFixed(3)})`;
            ctx.lineWidth = 1.15;
          } else if (pulseBoost > 0.14) {
            const rgb = toneToRgb(a.energy >= b.energy ? a.energyTone : b.energyTone);
            ctx.strokeStyle = `rgba(${rgb}, ${(0.12 + 0.42 * pulseBoost * ratio).toFixed(3)})`;
            ctx.lineWidth = 1.05;
          } else {
            ctx.strokeStyle = `rgba(161, 161, 170, ${(0.15 * ratio).toFixed(3)})`;
            ctx.lineWidth = 0.75;
          }
          ctx.stroke();
        }

        // Connect nearby nodes to active cursor
        if (aNearCursor) {
          const cRatio = 1 - Math.sqrt(aCursorSq) / CURSOR_RADIUS;
          ctx.beginPath();
          ctx.moveTo(a.x, ay);
          ctx.lineTo(pointer.x, pointer.y);
          ctx.strokeStyle = `rgba(225, 29, 72, ${(0.44 * cRatio).toFixed(3)})`;
          ctx.lineWidth = 0.95;
          ctx.stroke();
        }
      }

      // 4. Advance & draw travelling IRC data packets with fading trails
      for (let i = packets.length - 1; i >= 0; i--) {
        const pk = packets[i];
        if (stepPhysics) {
          pk.t += pk.speed;
        }
        if (pk.t >= 1) {
          pk.to.energy = Math.max(pk.to.energy, 0.75);
          pk.to.energyTone = pk.tone;
          packets.splice(i, 1);
          continue;
        }
        const ax = pk.from.x;
        const ay = nodeScreenY(pk.from);
        const bx = pk.to.x;
        const by = nodeScreenY(pk.to);
        const px = ax + (bx - ax) * pk.t;
        const py = ay + (by - ay) * pk.t;
        const tailT = Math.max(0, pk.t - 0.18);
        const tx = ax + (bx - ax) * tailT;
        const ty = ay + (by - ay) * tailT;
        const rgb = toneToRgb(pk.tone);

        ctx.beginPath();
        ctx.moveTo(tx, ty);
        ctx.lineTo(px, py);
        ctx.strokeStyle = `rgba(${rgb}, 0.72)`;
        ctx.lineWidth = 1.8;
        ctx.stroke();

        ctx.beginPath();
        ctx.arc(px, py, 2.2, 0, Math.PI * 2);
        ctx.fillStyle = `rgba(${rgb}, 0.95)`;
        ctx.fill();
      }

      // 5. Draw nodes, breathing hub rings & tactical port labels
      for (const n of nodes) {
        const ny = nodeScreenY(n);
        const nearCursor =
          pointer.active &&
          (n.x - pointer.x) * (n.x - pointer.x) + (ny - pointer.y) * (ny - pointer.y) < cursorSq;

        if (n.isHub) {
          const breathe = 0.5 + 0.5 * Math.sin(frameTick * 0.035 + n.phase);
          ctx.beginPath();
          ctx.arc(n.x, ny, n.r + 4.2 + breathe * 2.2 + n.energy * 2.5, 0, Math.PI * 2);
          const ringRgb = n.energy > 0.2 ? toneToRgb(n.energyTone) : "225, 29, 72";
          ctx.strokeStyle = `rgba(${ringRgb}, ${(0.16 + breathe * 0.14 + n.energy * 0.35).toFixed(3)})`;
          ctx.lineWidth = 0.9;
          ctx.stroke();
        }

        ctx.beginPath();
        ctx.arc(n.x, ny, n.r + n.energy * 1.1, 0, Math.PI * 2);
        if (n.energy > 0.18) {
          const rgb = toneToRgb(n.energyTone);
          ctx.fillStyle = `rgba(${rgb}, ${(0.58 + 0.38 * n.energy).toFixed(3)})`;
        } else if (n.isCrimson || nearCursor) {
          ctx.fillStyle = nearCursor ? "rgba(244, 63, 94, 0.88)" : "rgba(225, 29, 72, 0.68)";
        } else {
          ctx.fillStyle = `rgba(161, 161, 170, ${(0.32 + 0.18 * n.depth).toFixed(3)})`;
        }
        ctx.fill();

        if (n.hubLabel && (nearCursor || n.energy > 0.22 || n.isHub)) {
          const labelAlpha = nearCursor || n.energy > 0.22 ? 0.68 : 0.22;
          const labelRgb = n.energy > 0.22 ? toneToRgb(n.energyTone) : nearCursor ? "244, 63, 94" : "161, 161, 170";
          ctx.font = '600 9px "JetBrains Mono", monospace';
          ctx.fillStyle = `rgba(${labelRgb}, ${labelAlpha.toFixed(2)})`;
          ctx.fillText(n.hubLabel, n.x + 8, ny + 3);
        }
      }

      // 6. Subtle tactical cursor radar reticle on desktop
      if (pointer.active && !reducedMotion) {
        ctx.save();
        ctx.translate(pointer.x, pointer.y);
        ctx.strokeStyle = "rgba(225, 29, 72, 0.24)";
        ctx.lineWidth = 0.9;
        ctx.setLineDash([4, 5]);
        ctx.beginPath();
        ctx.arc(0, 0, 16, 0, Math.PI * 2);
        ctx.stroke();
        ctx.setLineDash([]);
        ctx.beginPath();
        ctx.moveTo(-22, 0);
        ctx.lineTo(-12, 0);
        ctx.moveTo(12, 0);
        ctx.lineTo(22, 0);
        ctx.moveTo(0, -22);
        ctx.lineTo(0, -12);
        ctx.moveTo(0, 12);
        ctx.lineTo(0, 22);
        ctx.strokeStyle = "rgba(225, 29, 72, 0.32)";
        ctx.stroke();
        ctx.restore();
      }

      // 7. Floating PING / PONG micro-readouts on click / terminal command
      for (let i = floatTags.length - 1; i >= 0; i--) {
        const ft = floatTags[i];
        if (stepPhysics) {
          ft.y += ft.vy;
          ft.alpha -= 0.014;
        }
        if (ft.alpha <= 0.02) {
          floatTags.splice(i, 1);
          continue;
        }
        ctx.font = '700 10px "JetBrains Mono", monospace';
        ctx.fillStyle = `rgba(${toneToRgb(ft.tone)}, ${ft.alpha.toFixed(3)})`;
        ctx.fillText(ft.text, ft.x + 10, ft.y);
      }
    }

    function loop() {
      if (document.hidden || reducedMotion) {
        rafId = null;
        return;
      }
      renderFrame(true);
      rafId = requestAnimationFrame(loop);
    }

    function startLoop() {
      if (reducedMotion) {
        renderFrame(false);
        return;
      }
      if (!rafId && !document.hidden) {
        rafId = requestAnimationFrame(loop);
      }
    }

    function stopLoop() {
      if (rafId) {
        cancelAnimationFrame(rafId);
        rafId = null;
      }
    }

    const onPointerMove = (e) => {
      pointer.x = e.clientX;
      pointer.y = e.clientY;
      pointer.active = true;
      if (reducedMotion) renderFrame(false);
    };

    const onPointerLeave = () => {
      pointer.active = false;
      pointer.x = -9999;
      pointer.y = -9999;
      if (reducedMotion) renderFrame(false);
    };

    const onClick = (e) => {
      if (reducedMotion) return;
      spawnPulse(e.clientX, e.clientY, "crimson", 230, 4.8, true, 1.0);
      spawnPacketBurstNear(e.clientX, e.clientY, "emerald", 5);
      spawnFloatTag(e.clientX, e.clientY, `PING :${simPort} • ${simLatency}ms`, "emerald");
    };

    const onIrcPacket = (e) => {
      if (reducedMotion) return;
      const detail = e.detail || {};
      const ox = typeof detail.originX === "number" ? detail.originX : width * 0.7;
      const oy = typeof detail.originY === "number" ? detail.originY : height * 0.35;
      const tone = detail.tone === "emerald" ? "emerald" : "crimson";
      spawnPulse(ox, oy, tone, Math.max(width, height) * 0.62, 7.6, true, 1.3);
      spawnPacketBurstNear(ox, oy, tone, 10);
      const label = detail.command ? `TX ${String(detail.command).slice(0, 18)}` : "IRC PACKET";
      spawnFloatTag(ox - 40, oy - 24, label, tone);
    };

    const onAmbientHop = (e) => {
      if (reducedMotion || document.hidden) return;
      const now = performance.now();
      if (now - lastAmbientHopAt < 900) return;
      lastAmbientHopAt = now;
      const tone = e.detail?.isOp ? "crimson" : "emerald";
      spawnAmbientPacket(tone);
    };

    const onResize = () => {
      clearTimeout(resizeTimer);
      resizeTimer = setTimeout(resizeCanvas, 120);
    };

    const onVisibility = () => {
      if (document.hidden) stopLoop();
      else startLoop();
    };

    const onMotionChange = (e) => {
      reducedMotion = e.matches;
      if (reducedMotion) {
        stopLoop();
        pulses = [];
        packets = [];
        floatTags = [];
        renderFrame(false);
      } else {
        startLoop();
      }
    };

    window.addEventListener("pointermove", onPointerMove, { passive: true });
    document.addEventListener("pointerleave", onPointerLeave, { passive: true });
    window.addEventListener("blur", onPointerLeave, { passive: true });
    window.addEventListener("click", onClick, { passive: true });
    window.addEventListener("irc-packet", onIrcPacket);
    window.addEventListener("irc-ambient-hop", onAmbientHop);
    window.addEventListener("resize", onResize, { passive: true });
    document.addEventListener("visibilitychange", onVisibility);
    motionQuery.addEventListener?.("change", onMotionChange);

    resizeCanvas();
    startLoop();

    return () => {
      stopLoop();
      clearTimeout(resizeTimer);
      window.removeEventListener("pointermove", onPointerMove);
      document.removeEventListener("pointerleave", onPointerLeave);
      window.removeEventListener("blur", onPointerLeave);
      window.removeEventListener("click", onClick);
      window.removeEventListener("irc-packet", onIrcPacket);
      window.removeEventListener("irc-ambient-hop", onAmbientHop);
      window.removeEventListener("resize", onResize);
      document.removeEventListener("visibilitychange", onVisibility);
      motionQuery.removeEventListener?.("change", onMotionChange);
    };
  })();

  window.addEventListener("pagehide", () => {
    meshCleanup();
    clearTimerRegistry(simTimers);
    clearTimerRegistry(widgetTimers);
    clearTimeout(serverCopyResetTimer);
    clearTimeout(qrCopyResetTimer);
    if (countUpRaf) cancelAnimationFrame(countUpRaf);
  });

  loadReleases();
})();
