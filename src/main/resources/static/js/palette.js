import { h, icon } from "./ui.js";

let opened = null;

/**
 * Quick search box (Ctrl+K / Cmd+K).
 * commands: [{ group, label, icon, hint, run }] shown and filtered instantly.
 * search(text): resolves to more items from the server.
 */
export function openPalette({ commands, search }) {
    if (opened) return;
    const input = h("input", { placeholder: "Search files, pages and actions...", autocomplete: "off", spellcheck: "false", "aria-label": "Quick search" });
    const list = h("div", { class: "pal-list", role: "listbox" });
    const box = h("div", { class: "palette", role: "dialog", "aria-modal": "true" },
        h("div", { class: "pal-input" }, icon("search"), input, h("kbd", {}, "Esc")),
        list,
        h("div", { class: "pal-foot" }, h("span", {}, "↑ ↓ to move"), h("span", {}, "Enter to open")));
    const overlay = h("div", { class: "overlay pal-overlay" }, box);
    const before = document.activeElement;
    let items = [];
    let active = 0;
    let found = [];
    let waiting = false;
    let timer;
    let sequence = 0;

    const close = () => {
        clearTimeout(timer);
        overlay.remove();
        opened = null;
        before?.focus?.({ preventScroll: true });
    };
    const choose = item => { close(); item.run(); };
    const highlight = () => {
        list.querySelectorAll(".pal-item").forEach((el, i) => {
            el.classList.toggle("on", i === active);
            if (i === active) el.scrollIntoView({ block: "nearest" });
        });
    };
    const draw = () => {
        const text = input.value.trim().toLowerCase();
        items = [...found, ...commands.filter(c => !text || c.label.toLowerCase().includes(text))];
        active = Math.min(active, Math.max(items.length - 1, 0));
        let group = "";
        const nodes = [];
        items.forEach((item, i) => {
            if (item.group !== group) { group = item.group; nodes.push(h("h4", {}, group)); }
            nodes.push(h("button", {
                type: "button", class: "pal-item", role: "option",
                onclick: () => choose(item),
                onmousemove: () => { if (active !== i) { active = i; highlight(); } },
            }, icon(item.icon),
            h("span", {}, h("b", {}, item.label), item.hint && h("small", {}, item.hint))));
        });
        if (!items.length) nodes.push(h("p", { class: "muted pal-empty" }, waiting ? "Searching..." : "Nothing found"));
        list.replaceChildren(...nodes);
        highlight();
    };

    input.addEventListener("input", () => {
        const text = input.value.trim();
        active = 0;
        clearTimeout(timer);
        const mine = ++sequence;
        waiting = text !== "";
        if (!text) found = [];
        draw();
        if (!text) return;
        timer = setTimeout(async () => {
            const result = await search(text).catch(() => []);
            if (mine !== sequence || !overlay.isConnected) return; // an older answer arrived late
            found = result;
            waiting = false;
            active = 0;
            draw();
        }, 180);
    });
    overlay.addEventListener("keydown", event => {
        if (event.key === "Escape") { event.preventDefault(); close(); }
        else if (event.key === "ArrowDown" || event.key === "ArrowUp") {
            event.preventDefault();
            if (!items.length) return;
            active = (active + (event.key === "ArrowDown" ? 1 : -1) + items.length) % items.length;
            highlight();
        } else if (event.key === "Enter" && items[active]) { event.preventDefault(); choose(items[active]); }
    });
    overlay.addEventListener("mousedown", event => { if (event.target === overlay) close(); });

    document.body.append(overlay);
    opened = overlay;
    draw();
    input.focus();
}
