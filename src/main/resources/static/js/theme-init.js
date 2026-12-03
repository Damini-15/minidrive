// Runs before the page is drawn, so a dark page never flashes white first.
try {
    if (localStorage.getItem("cv-theme") === "dark") document.documentElement.dataset.theme = "dark";
} catch { /* storage can be blocked; stay light */ }
