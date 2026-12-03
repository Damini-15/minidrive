const ICONS = {
    home: '<path d="M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/>',
    folder: '<path d="M3 6a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>',
    share: '<circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="m8.6 13.5 6.8 4M15.4 6.5l-6.8 4"/>',
    star: '<path d="m12 3 2.8 5.7 6.2.9-4.5 4.4 1 6.2L12 17.3l-5.5 2.9 1-6.2L3 9.6l6.2-.9z"/>',
    clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
    trash: '<path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3"/>',
    user: '<circle cx="12" cy="8" r="4"/><path d="M4 21c0-4 4-6 8-6s8 2 8 6"/>',
    upload: '<path d="M12 16V4m0 0L7 9m5-5 5 5M4 16v4h16v-4"/>',
    download: '<path d="M12 4v12m0 0-5-5m5 5 5-5M4 20h16"/>',
    eye: '<path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/>',
    edit: '<path d="M4 20h4L19 9l-4-4L4 16zM13.5 6.5l4 4"/>',
    move: '<path d="M3 6a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM9 13h7m0 0-2.5-2.5M16 13l-2.5 2.5"/>',
    x: '<path d="M6 6l12 12M18 6 6 18"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    file: '<path d="M6 3h8l5 5v13H6zM14 3v5h5"/>',
    image: '<rect x="3" y="4" width="18" height="16" rx="2"/><circle cx="9" cy="10" r="1.5"/><path d="m21 16-5-5-9 9"/>',
    restore: '<path d="M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5"/>',
    sort: '<path d="M8 5v14m0 0-3-3m3 3 3-3M16 19V5m0 0-3 3m3-3 3 3"/>',
    camera: '<path d="M4 8h3l2-3h6l2 3h3v11H4z"/><circle cx="12" cy="13" r="3.5"/>',
    list: '<path d="M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01"/>',
    search: '<circle cx="11" cy="11" r="7"/><path d="m20 20-4-4"/>',
    moon: '<path d="M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"/>',
    sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M2 12h2M20 12h2M5 5l1.5 1.5M17.5 17.5 19 19M19 5l-1.5 1.5M6.5 17.5 5 19"/>',
    grid: '<rect x="4" y="4" width="6" height="6" rx="1"/><rect x="14" y="4" width="6" height="6" rx="1"/><rect x="4" y="14" width="6" height="6" rx="1"/><rect x="14" y="14" width="6" height="6" rx="1"/>',
};

export function icon(name, extra = "") {
    const span = document.createElement("span");
    span.style.display = "contents";
    span.innerHTML = `<svg class="i ${extra}" viewBox="0 0 24 24">${ICONS[name] || ""}</svg>`;
    return span.firstChild;
}

/** Tiny DOM builder. Text children are inserted as text, never as HTML. */
export function h(tag, attrs = {}, ...children) {
    const el = document.createElement(tag);
    for (const [key, value] of Object.entries(attrs || {})) {
        if (value == null || value === false) continue;
        if (key.startsWith("on")) el.addEventListener(key.slice(2), value);
        else if (key === "class") el.className = value;
        else el.setAttribute(key, value === true ? "" : value);
    }
    const add = child => {
        if (child == null || child === false) return;
        if (Array.isArray(child)) child.forEach(add);
        else el.append(child instanceof Node ? child : document.createTextNode(String(child)));
    };
    children.forEach(add);
    return el;
}

/** Fades an element out, then removes it. */
function leave(el) {
    el.classList.add("leaving");
    setTimeout(() => el.remove(), 200);
}

export function toast(message, kind = "info") {
    const box = document.getElementById("toasts");
    const el = h("div", { class: `toast ${kind}` }, message);
    box.append(el);
    setTimeout(() => leave(el), 4200);
}

/**
 * Opens a modal. buttons: [{ label, kind, onClick }] where onClick may return
 * false to keep the modal open.
 */
export function modal({ title, content, buttons = [], wide = false, className = "", onClose }) {
    const overlay = h("div", { class: "overlay" });
    const close = () => {
        leave(overlay);
        document.removeEventListener("keydown", onKey);
        if (onClose) onClose();
    };
    const onKey = event => { if (event.key === "Escape") close(); };

    const footer = buttons.length
        ? h("footer", {}, buttons.map(b => h("button", {
            class: `btn btn-${b.kind || "ghost"}`,
            type: "button",
            onclick: async event => {
                const button = event.currentTarget;
                button.disabled = true;
                try {
                    if (!b.onClick || (await b.onClick()) !== false) close();
                } finally {
                    button.disabled = false;
                }
            },
        }, b.label)))
        : null;

    const box = h("div", { class: `modal ${wide ? "wide" : ""} ${className}`, role: "dialog", "aria-modal": "true" },
        h("header", {}, h("h3", {}, title),
            h("button", { class: "ibtn", type: "button", "aria-label": "Close", onclick: close }, icon("x"))),
        h("div", { class: "body" }, content),
        footer);

    overlay.append(box);
    overlay.addEventListener("mousedown", event => { if (event.target === overlay) close(); });
    document.addEventListener("keydown", onKey);
    document.body.append(overlay);
    return { close, el: box };
}

export function confirmDialog({ title, message, confirmLabel = "Confirm", danger = false }) {
    return new Promise(resolve => {
        let answered = false;
        const done = value => { answered = true; resolve(value); };
        const dlg = modal({
            title,
            content: h("p", {}, message),
            buttons: [
                { label: "Cancel", kind: "ghost", onClick: () => done(false) },
                { label: confirmLabel, kind: danger ? "danger" : "primary", onClick: () => done(true) },
            ],
        });
        new MutationObserver((_, observer) => {
            if (!document.body.contains(dlg.el)) {
                observer.disconnect();
                if (!answered) resolve(false);
            }
        }).observe(document.body, { childList: true });
    });
}

/** Resolves to the entered text, or null when cancelled. */
export function promptDialog({ title, label, value = "", confirmLabel = "Save" }) {
    return new Promise(resolve => {
        let answered = false;
        const input = h("input", { class: "input", value, maxlength: "100", autofocus: true });
        const submit = () => {
            if (!input.value.trim()) return false;
            answered = true;
            resolve(input.value.trim());
            return true;
        };
        const dlg = modal({
            title,
            content: h("div", { class: "field" }, h("label", {}, label), input),
            buttons: [
                { label: "Cancel", kind: "ghost", onClick: () => { answered = true; resolve(null); } },
                { label: confirmLabel, kind: "primary", onClick: submit },
            ],
        });
        input.addEventListener("keydown", event => {
            if (event.key === "Enter" && submit() !== false) dlg.close();
        });
        setTimeout(() => { input.focus(); input.select(); }, 30);
        new MutationObserver((_, observer) => {
            if (!document.body.contains(dlg.el)) {
                observer.disconnect();
                if (!answered) resolve(null);
            }
        }).observe(document.body, { childList: true });
    });
}
