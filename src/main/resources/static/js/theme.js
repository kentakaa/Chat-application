(function () {
  const THEME_KEY = "devchat.theme";
  const ACCENT_KEY = "devchat.accent";
  const ACCENTS = ["purple", "blue", "emerald", "rose", "amber"];
  const root = document.documentElement;

  function readStorage(key) {
    try {
      return window.localStorage.getItem(key);
    } catch (error) {
      return null;
    }
  }

  function writeStorage(key, value) {
    try {
      window.localStorage.setItem(key, value);
    } catch (error) {
      return;
    }
  }

  function preferredTheme() {
    if (window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches) {
      return "dark";
    }
    return "light";
  }

  const storedTheme = readStorage(THEME_KEY);
  const storedAccent = readStorage(ACCENT_KEY);
  let theme = storedTheme === "light" || storedTheme === "dark" ? storedTheme : preferredTheme();
  let accent = ACCENTS.includes(storedAccent) ? storedAccent : "purple";
  let popover = null;
  let activeAnchor = null;

  function apply() {
    root.setAttribute("data-theme", theme);
    root.setAttribute("data-accent", accent);
    root.style.colorScheme = theme;
    syncControls();
  }

  function syncControls() {
    document.querySelectorAll("[data-theme-toggle]").forEach((button) => {
      const label = theme === "dark" ? "Switch to light theme" : "Switch to dark theme";
      button.setAttribute("aria-label", label);
      button.setAttribute("title", label);
      button.setAttribute("aria-pressed", String(theme === "dark"));
    });
    if (!popover) {
      return;
    }
    popover.querySelectorAll("[data-accent-option]").forEach((button) => {
      const isActive = button.getAttribute("data-accent-option") === accent;
      button.classList.toggle("active", isActive);
      button.setAttribute("aria-pressed", String(isActive));
    });
  }

  function setTheme(nextTheme) {
    theme = nextTheme === "dark" ? "dark" : "light";
    writeStorage(THEME_KEY, theme);
    apply();
  }

  function setAccent(nextAccent) {
    if (!ACCENTS.includes(nextAccent)) {
      return;
    }
    accent = nextAccent;
    writeStorage(ACCENT_KEY, accent);
    apply();
  }

  function buildPopover() {
    if (popover || !document.body) {
      return;
    }
    popover = document.createElement("div");
    popover.className = "accent-popover";
    popover.setAttribute("role", "dialog");
    popover.setAttribute("aria-label", "Choose accent color");

    const title = document.createElement("p");
    title.className = "accent-popover-title";
    title.textContent = "Accent color";
    popover.appendChild(title);

    const options = document.createElement("div");
    options.className = "accent-options";
    ACCENTS.forEach((value) => {
      const button = document.createElement("button");
      button.type = "button";
      button.className = "accent-swatch";
      button.setAttribute("data-accent-option", value);
      button.setAttribute("aria-label", value.charAt(0).toUpperCase() + value.slice(1) + " accent");
      button.addEventListener("click", () => {
        setAccent(value);
        closePopover();
      });
      options.appendChild(button);
    });
    popover.appendChild(options);
    document.body.appendChild(popover);
    syncControls();
  }

  function positionPopover(anchor) {
    if (!popover) {
      return;
    }
    const rect = anchor.getBoundingClientRect();
    const popoverWidth = popover.offsetWidth || 210;
    const popoverHeight = popover.offsetHeight || 72;
    let left = rect.right - popoverWidth;
    left = Math.max(12, Math.min(left, window.innerWidth - popoverWidth - 12));
    let top = rect.bottom + 10;
    if (top + popoverHeight > window.innerHeight - 12) {
      top = Math.max(12, rect.top - popoverHeight - 10);
    }
    popover.style.left = left + "px";
    popover.style.top = top + "px";
  }

  function openPopover(anchor) {
    buildPopover();
    if (!popover) {
      return;
    }
    activeAnchor = anchor;
    positionPopover(anchor);
    syncControls();
    popover.classList.add("open");
  }

  function closePopover() {
    if (!popover) {
      return;
    }
    popover.classList.remove("open");
    activeAnchor = null;
  }

  function bindControls() {
    document.querySelectorAll("[data-theme-toggle]").forEach((button) => {
      if (button.dataset.themeBound === "true") {
        return;
      }
      button.dataset.themeBound = "true";
      button.addEventListener("click", () => {
        setTheme(theme === "dark" ? "light" : "dark");
      });
    });

    document.querySelectorAll("[data-accent-toggle]").forEach((button) => {
      if (button.dataset.accentBound === "true") {
        return;
      }
      button.dataset.accentBound = "true";
      button.addEventListener("click", (event) => {
        event.stopPropagation();
        if (popover && popover.classList.contains("open") && activeAnchor === button) {
          closePopover();
          return;
        }
        openPopover(button);
      });
    });
    syncControls();
  }

  apply();

  document.addEventListener("DOMContentLoaded", () => {
    buildPopover();
    bindControls();
    apply();
  });

  document.addEventListener("click", (event) => {
    if (!popover || !popover.classList.contains("open")) {
      return;
    }
    if (popover.contains(event.target)) {
      return;
    }
    if (activeAnchor && activeAnchor.contains(event.target)) {
      return;
    }
    closePopover();
  });

  document.addEventListener("keydown", (event) => {
    if (event.key === "Escape") {
      closePopover();
    }
  });

  window.addEventListener("resize", () => {
    if (popover && popover.classList.contains("open") && activeAnchor) {
      positionPopover(activeAnchor);
    }
  });

  if (window.matchMedia) {
    const media = window.matchMedia("(prefers-color-scheme: dark)");
    const handleSystemChange = (event) => {
      if (readStorage(THEME_KEY) !== "light" && readStorage(THEME_KEY) !== "dark") {
        theme = event.matches ? "dark" : "light";
        apply();
      }
    };
    if (typeof media.addEventListener === "function") {
      media.addEventListener("change", handleSystemChange);
    }
  }
})();
