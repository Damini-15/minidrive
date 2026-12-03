import { api, fmtSize, fmtDate, timeAgo } from "./api.js";
import { h, icon, toast, modal, confirmDialog, promptDialog } from "./ui.js";
import { send, uploadTask } from "./uploads.js";
import { onRightClick } from "./menu.js";
import { openPalette } from "./palette.js";

const ALLOWED = ["pdf", "docx", "jpg", "jpeg", "png"];
const MAX_BYTES = 10 * 1024 * 1024;
const RANK = { VIEW: 1, DOWNLOAD: 2, RESHARE: 3, OWNER: 4 };
const NAV = [
    ["dashboard", "Dashboard", "home"],
    ["files", "My Files", "folder"],
    ["shared", "Shared", "share"],
    ["starred", "Starred", "star"],
    ["recent", "Recent", "clock"],
    ["trash", "Trash", "trash"],
    ["profile", "Profile", "user"],
];
const PERMISSION_LABEL = { VIEW: "View only", DOWNLOAD: "Download", RESHARE: "Re-share" };
const SEGMENT_COLORS = {
    images: "#ffb26b", pdf: "#5bd0e8", word: "#7c8cfa", other: "#b8c4ff", trash: "#fb8a8a", versions: "#a78bfa",
};

const state = {
    view: "dashboard",
    folderId: null,
    folders: [],
    sort: "date",
    dir: "desc",
    kind: "",
    q: "",
    profile: null,
    stats: null,
    avatarV: Number(sessionStorage.getItem("cv-avatar-v")) || 1,
    sharedTab: "with",
};
let renderToken = 0;

const viewEl = document.getElementById("view");
const sideEl = document.getElementById("side");
const searchEl = document.getElementById("search");
const kindEl = document.getElementById("kindFilter");

// ---------- shared bits ----------

const can = (file, level) => RANK[file.permission] >= RANK[level];

/** Pictures already downloaded in this visit, so redrawing a list shows them at once. */
const pictures = new Map();

function showPicture(holder, src) {
    const known = pictures.get(src);
    if (known) {
        holder.replaceChildren(known.cloneNode());
        return;
    }
    const img = h("img", { src, alt: "" });
    img.onload = () => {
        pictures.set(src, img.cloneNode());
        img.classList.add("fade-img");
        holder.replaceChildren(img);
    };
}

function avatar(user, size = 40) {
    const box = h("div", { class: "avatar", style: `width:${size}px;height:${size}px;font-size:${Math.round(size * .4)}px` },
        (user.userName || user.email || "?").charAt(0).toUpperCase());
    if (user.hasAvatar) showPicture(box, `/api/users/${user.id}/avatar?v=${state.avatarV}`);
    return box;
}

function fileThumb(file, cls = "thumb") {
    const box = h("div", { class: `${cls} kind-${file.kind}` }, icon(file.kind === "images" ? "image" : "file"));
    if (file.kind === "images" || file.kind === "pdf") showPicture(box, `/api/files/${file.id}/thumbnail?v=${file.version}`);
    return box;
}

const ibtn = (name, title, onclick, extra = "") =>
    h("button", { class: `ibtn ${extra}`, title, "aria-label": title, type: "button", onclick }, icon(name));

const empty = (iconName, text) => h("div", { class: "empty" }, icon(iconName), h("div", {}, text));

async function act(fn, success) {
    try {
        const result = await fn();
        if (success) toast(success, "success");
        return result || true; // an empty reply (204 No Content) still means it worked
    } catch (error) {
        toast(error.message, "error");
        return false;
    }
}

// ---------- file actions ----------

function previewFile(file) {
    const url = `/api/files/${file.id}/preview`;
    let content;
    if (file.kind === "images") content = h("img", { class: "preview-img", src: url, alt: file.name });
    else if (file.kind === "pdf") content = h("iframe", { class: "preview-frame", src: url, title: file.name });
    else content = h("p", {}, "A preview is not available for this file type.",
            can(file, "DOWNLOAD") ? " Download it to open it." : "");
    modal({ title: file.name, content, wide: file.kind !== "word" });
}

async function downloadFile(file) {
    await act(async () => {
        const blob = await api(`/files/${file.id}/download`, { blob: true });
        const url = URL.createObjectURL(blob);
        const link = h("a", { href: url, download: file.name });
        document.body.append(link);
        link.click();
        link.remove();
        URL.revokeObjectURL(url);
    });
    loadStats();
}

async function renameFile(file) {
    const name = await promptDialog({ title: "Rename file", label: "File name", value: file.name });
    if (name && name !== file.name) {
        if (await act(() => api(`/files/${file.id}/rename`, { method: "PATCH", json: { name } }), "File renamed")) refresh();
    }
}

async function moveFile(file) {
    const folders = await api("/folders");
    const select = h("select", { class: "input" },
        h("option", { value: "" }, "My Files (no folder)"),
        folders.map(f => h("option", { value: f.id, selected: f.id === file.folderId }, f.name)));
    modal({
        title: "Move file",
        content: h("div", { class: "field" }, h("label", {}, `Move "${file.name}" to`), select),
        buttons: [
            { label: "Cancel", kind: "ghost" },
            {
                label: "Move", kind: "primary", onClick: async () => {
                    const ok = await act(() => api(`/files/${file.id}/move`, {
                        method: "PATCH", json: { folderId: select.value ? Number(select.value) : null },
                    }), "File moved");
                    if (!ok) return false;
                    refresh();
                },
            },
        ],
    });
}

async function trashFile(file) {
    const ok = await confirmDialog({
        title: "Move to trash?",
        message: `"${file.name}" will be moved to the trash. You can restore it from there.`,
        confirmLabel: "Move to trash", danger: true,
    });
    if (ok && await act(() => api(`/files/${file.id}`, { method: "DELETE" }), "Moved to trash")) refresh();
}

function fileActions(file) {
    const slot = () => h("span", { class: "slot" }); // keeps columns aligned when a button is not allowed
    return h("div", { class: "acts" },
        can(file, "OWNER") ? starButton(file) : slot(),
        ibtn("eye", "Preview", () => previewFile(file)),
        can(file, "DOWNLOAD") ? ibtn("download", "Download", () => downloadFile(file)) : slot(),
        can(file, "RESHARE") ? ibtn("share", "Share", () => openShare(file)) : slot(),
        can(file, "OWNER") ? ibtn("edit", "Rename", () => renameFile(file)) : slot(),
        can(file, "OWNER") ? ibtn("move", "Move to folder", () => moveFile(file)) : slot(),
        can(file, "OWNER") ? ibtn("trash", "Delete", () => trashFile(file), "danger") : slot());
}

// ---------- right-click menu ----------

/** Menu entries for a file; only what this user is allowed to do. */
function fileMenu(file, starButtonEl) {
    const items = [{ label: "Preview", icon: "eye", run: () => previewFile(file) }];
    if (can(file, "DOWNLOAD")) items.push({ label: "Download", icon: "download", run: () => downloadFile(file) });
    if (can(file, "RESHARE")) items.push({ label: "Share", icon: "share", run: () => openShare(file) });
    if (can(file, "OWNER")) {
        items.push(
            { label: file.starred ? "Remove star" : "Add star", icon: "star", run: async () => {
                if (starButtonEl) { starButtonEl.click(); return; }
                if (await act(() => api(`/files/${file.id}/star`, { method: "PATCH", json: { starred: !file.starred } }))) render();
            } },
            { label: "Rename", icon: "edit", run: () => renameFile(file) },
            { label: "Move to folder", icon: "move", run: () => moveFile(file) },
            { label: "Version history", icon: "clock", run: () => openVersions(file) },
            { label: "Delete", icon: "trash", danger: true, run: () => trashFile(file) });
    }
    return items;
}

const withMenu = (element, file) => onRightClick(element, () => fileMenu(file));

// ---------- public links ----------

const linkUrl = token => `${location.origin}/share.html#${token}`;

async function copyText(text) {
    try {
        await navigator.clipboard.writeText(text);
        toast("Link copied", "success");
    } catch {
        toast("Could not copy. Select the link and copy it manually.", "error");
    }
}

function openPublicLinks(file) {
    const days = h("select", { class: "select", "aria-label": "Link lasts for" },
        h("option", { value: "1" }, "Expires in 1 day"),
        h("option", { value: "7", selected: true }, "Expires in 7 days"),
        h("option", { value: "30" }, "Expires in 30 days"));
    const password = h("input", { class: "input", type: "password", maxlength: "64", autocomplete: "new-password", placeholder: "Password (optional)" });
    const list = h("div", { class: "access" });

    const load = async () => {
        const links = await api(`/files/${file.id}/links`).catch(() => []);
        list.replaceChildren(
            h("h4", {}, links.length ? "Active links" : "No active links"),
            ...links.map(link => h("div", { class: "link-row" },
                h("input", { class: "input", readonly: true, value: linkUrl(link.token), "aria-label": "Link address", onfocus: e => e.target.select() }),
                h("div", { class: "link-meta" },
                    h("small", { class: "muted" }, `Expires ${fmtDate(link.expiresAt)} · ${link.hasPassword ? "password protected" : "no password"} · opened ${link.openCount}×`),
                    h("div", { class: "row" },
                        h("button", { class: "link", type: "button", onclick: () => copyText(linkUrl(link.token)) }, "Copy"),
                        h("button", { class: "link danger-link", type: "button", onclick: async () => {
                            if (await act(() => api(`/links/${link.id}`, { method: "DELETE" }), "Link disabled")) load();
                        } }, "Disable"))))));
    };

    modal({
        title: `Public link for "${file.name}"`,
        content: h("div", {},
            h("p", { class: "muted" }, "Anyone with the link can open this file without an account until it expires."),
            h("div", { class: "link-form" }, days, password),
            list),
        buttons: [
            { label: "Done", kind: "ghost" },
            {
                label: "Create link", kind: "primary", onClick: async () => {
                    const link = await act(() => api(`/files/${file.id}/links`, {
                        method: "POST", json: { days: Number(days.value), password: password.value },
                    }), "Link created");
                    if (link) { password.value = ""; load(); }
                    return false;
                },
            },
        ],
    });
    load();
}

// ---------- share dialog ----------

const PERMISSION_OPTIONS = [
    ["VIEW", "Viewer - can only view"],
    ["DOWNLOAD", "Downloader - can view and download"],
    ["RESHARE", "Can re-share - view, download and share"],
];

function openShare(file) {
    const chosen = new Map();
    const chips = [];
    const input = h("input", { placeholder: "Add people by name or email", autocomplete: "off", "aria-label": "Search users" });
    const field = h("div", { class: "share-field" }, input);
    const dropdown = h("div", { class: "suggest hidden" });
    const select = h("select", { class: "select", style: "height:46px" },
        PERMISSION_OPTIONS.filter(([value]) => RANK[value] <= RANK[file.permission])
            .map(([value, label]) => h("option", { value }, label)));
    const access = h("div", { class: "access" });
    let timer;
    let sequence = 0;

    const redrawChips = () => {
        field.replaceChildren(...[...chosen.values()].map(user => h("span", { class: "chip" },
            avatar(user, 24), h("span", {}, user.userName),
            h("button", { type: "button", "aria-label": `Remove ${user.userName}`, onclick: () => { chosen.delete(user.email); redrawChips(); } }, icon("x")))), input);
    };
    const pick = user => {
        chosen.set(user.email, user);
        input.value = "";
        dropdown.classList.add("hidden");
        redrawChips();
        input.focus();
    };
    const suggest = async () => {
        const mine = ++sequence;
        let users;
        try { users = await api(`/users/search?q=${encodeURIComponent(input.value.trim())}`); } catch { return; }
        if (mine !== sequence) return;
        users = users.filter(u => !chosen.has(u.email));
        dropdown.replaceChildren(...(users.length
            ? users.map(u => h("button", { class: "suggest-item", type: "button", onmousedown: e => { e.preventDefault(); pick(u); } },
                avatar(u, 32), h("div", {}, h("b", {}, u.userName), h("small", {}, u.email))))
            : [h("div", { class: "suggest-empty" }, "No users found")]));
        dropdown.classList.remove("hidden");
    };
    input.addEventListener("input", () => { clearTimeout(timer); timer = setTimeout(suggest, 150); });
    input.addEventListener("focus", suggest);
    input.addEventListener("blur", () => dropdown.classList.add("hidden"));
    input.addEventListener("keydown", event => {
        if (event.key === "Enter") {
            event.preventDefault();
            dropdown.querySelector(".suggest-item")?.dispatchEvent(new MouseEvent("mousedown", { bubbles: true, cancelable: true }));
        } else if (event.key === "Backspace" && !input.value && chosen.size) {
            chosen.delete([...chosen.keys()].pop());
            redrawChips();
        }
    });

    const loadAccess = async () => {
        if (file.permission !== "OWNER") {
            access.replaceChildren(h("p", { class: "muted" }, "You can share this file with up to your own level of access."));
            return;
        }
        const shares = await api(`/files/${file.id}/shares`).catch(() => []);
        access.replaceChildren(
            h("h4", {}, shares.length ? "People with access" : "Not shared with anyone yet"),
            ...shares.map(s => h("div", { class: "list-row" },
                avatar(s.user, 34),
                h("div", { class: "meta" }, h("b", {}, s.user.userName), h("small", {}, s.user.email)),
                h("span", { class: `badge ${s.permission}` }, PERMISSION_OPTIONS.find(o => o[0] === s.permission)?.[1].split(" - ")[0] ?? s.permission),
                ibtn("x", "Remove access", async () => {
                    if (await act(() => api(`/files/shares/${s.id}`, { method: "DELETE" }), "Access removed")) { loadAccess(); loadStats(); refreshIfList(); }
                }, "danger"))));
    };

    modal({
        title: `Share "${file.name}"`,
        className: "share",
        content: h("div", {},
            h("div", { class: "share-row" }, h("div", { class: "share-wrap", style: "flex:1" }, field, dropdown), select),
            access,
            file.permission === "OWNER" && h("button", { class: "link public-link-btn", type: "button", onclick: () => openPublicLinks(file) },
                "Create a public link (no account needed) →")),
        buttons: [
            { label: "Done", kind: "ghost" },
            {
                label: "Share", kind: "primary", onClick: async () => {
                    if (!chosen.size) { toast("Choose at least one person", "error"); return false; }
                    for (const user of [...chosen.values()]) {
                        const ok = await act(() => api(`/files/${file.id}/share`, {
                            method: "POST", json: { email: user.email, permission: select.value },
                        }), `Shared with ${user.userName}`);
                        if (ok) chosen.delete(user.email);
                    }
                    redrawChips();
                    loadAccess();
                    loadStats();
                    refreshIfList();
                    return false; // keep the dialog open to show who has access
                },
            },
        ],
    });
    loadAccess();
}

const refreshIfList = () => { if (["files", "dashboard", "shared"].includes(state.view)) render(); };

// ---------- profile photo cropper ----------

/** Lets the user drag and zoom a photo inside a circle. Resolves to a JPEG Blob, or null if cancelled. */
function cropPhoto(file) {
    return new Promise(resolve => {
        const SIZE = 280;       // on-screen crop area
        const OUT = 400;        // exported pixels
        const url = URL.createObjectURL(file);
        const img = new Image();
        img.onerror = () => { URL.revokeObjectURL(url); toast("That image could not be read", "error"); resolve(null); };
        img.onload = () => {
            const base = Math.max(SIZE / img.width, SIZE / img.height); // smallest scale that still covers the circle
            let zoom = 1, x = 0, y = 0;                                 // x,y = image centre offset from crop centre
            const canvas = h("canvas", { width: SIZE, height: SIZE, class: "crop-canvas" });
            const ctx = canvas.getContext("2d");

            const clamp = () => {
                const w = img.width * base * zoom, hgt = img.height * base * zoom;
                x = Math.min((w - SIZE) / 2, Math.max(-(w - SIZE) / 2, x));
                y = Math.min((hgt - SIZE) / 2, Math.max(-(hgt - SIZE) / 2, y));
            };
            const paint = (target, size) => {
                const k = size / SIZE, w = img.width * base * zoom * k, hgt = img.height * base * zoom * k;
                target.drawImage(img, size / 2 + x * k - w / 2, size / 2 + y * k - hgt / 2, w, hgt);
            };
            const draw = () => {
                clamp();
                ctx.clearRect(0, 0, SIZE, SIZE);
                paint(ctx, SIZE);
                // darken everything outside the circle
                ctx.save();
                ctx.fillStyle = "rgba(20, 20, 40, .55)";
                ctx.beginPath();
                ctx.rect(0, 0, SIZE, SIZE);
                ctx.arc(SIZE / 2, SIZE / 2, SIZE / 2 - 2, 0, Math.PI * 2, true);
                ctx.fill("evenodd");
                ctx.restore();
                ctx.strokeStyle = "#fff";
                ctx.lineWidth = 2;
                ctx.beginPath();
                ctx.arc(SIZE / 2, SIZE / 2, SIZE / 2 - 2, 0, Math.PI * 2);
                ctx.stroke();
            };

            let drag = null;
            canvas.addEventListener("pointerdown", e => { drag = { px: e.clientX, py: e.clientY, x, y }; canvas.setPointerCapture(e.pointerId); canvas.classList.add("grabbing"); });
            canvas.addEventListener("pointermove", e => { if (drag) { x = drag.x + e.clientX - drag.px; y = drag.y + e.clientY - drag.py; draw(); } });
            const stop = () => { drag = null; canvas.classList.remove("grabbing"); };
            canvas.addEventListener("pointerup", stop);
            canvas.addEventListener("pointercancel", stop);

            const slider = h("input", { type: "range", min: "1", max: "4", step: "0.01", value: "1", "aria-label": "Zoom", class: "crop-zoom" });
            slider.addEventListener("input", () => { zoom = Number(slider.value); draw(); });
            canvas.addEventListener("wheel", e => {
                e.preventDefault();
                zoom = Math.min(4, Math.max(1, zoom - e.deltaY * 0.002));
                slider.value = zoom;
                draw();
            }, { passive: false });

            draw();
            let done = false;
            const finish = value => { if (!done) { done = true; URL.revokeObjectURL(url); resolve(value); } };

            modal({
                title: "Adjust your photo",
                className: "crop",
                content: h("div", { class: "crop-body" },
                    canvas,
                    h("div", { class: "crop-controls" }, h("small", {}, "−"), slider, h("small", {}, "+")),
                    h("p", { class: "muted" }, "Drag to reposition, use the slider or scroll to zoom.")),
                buttons: [
                    { label: "Cancel", kind: "ghost", onClick: () => finish(null) },
                    {
                        label: "Save photo", kind: "primary", onClick: async () => {
                            const out = document.createElement("canvas");
                            out.width = out.height = OUT;
                            const octx = out.getContext("2d");
                            octx.fillStyle = "#fff";
                            octx.fillRect(0, 0, OUT, OUT);
                            paint(octx, OUT);
                            await new Promise(done => out.toBlob(blob => { finish(blob); done(); }, "image/jpeg", 0.9));
                        },
                    },
                ],
                onClose: () => finish(null),
            });
        };
        img.src = url;
    });
}

// ---------- uploads ----------

/** The user's own file with this name in the folder being uploaded to, if there is one. */
async function sameName(name, folderId) {
    const list = await api(`/files${folderId ? `?folderId=${folderId}` : ""}`).catch(() => []);
    return list.find(f => f.name.toLowerCase() === name.toLowerCase());
}

/** Resolves to "version", "both" or null (cancelled). */
function askSameName(name) {
    return new Promise(resolve => {
        let choice = null;
        modal({
            title: "File already exists",
            content: h("p", {}, `You already have "${name}" here. Save this upload as a new version of it, or keep both as separate files?`),
            buttons: [
                { label: "Keep both", kind: "ghost", onClick: () => { choice = "both"; } },
                { label: "New version", kind: "primary", onClick: () => { choice = "version"; } },
            ],
            onClose: () => resolve(choice),
        });
    });
}

async function uploadVersion(target, file, task = uploadTask(target.name)) {
    const form = new FormData();
    form.append("file", file);
    try {
        const { version } = await send(`/files/${target.id}/versions`, form, task.progress);
        task.done(`Saved as version ${version}`);
        return true;
    } catch (e) {
        task.fail(e.message);
        return false;
    }
}

async function uploadFiles(list) {
    // the folder is fixed now, even if the user opens another page while files are uploading
    const folderId = state.view === "files" ? state.folderId : null;
    const queue = [...list].map(file => ({ file, task: uploadTask(file.name) }));
    for (const { file, task } of queue) {
        const ext = file.name.split(".").pop().toLowerCase();
        if (!ALLOWED.includes(ext)) { task.fail("Only PDF, DOCX, JPG, JPEG and PNG files are allowed"); continue; }
        if (file.size > MAX_BYTES) { task.fail(`Files can be at most ${fmtSize(MAX_BYTES)}`); continue; }
        const existing = await sameName(file.name, folderId);
        if (existing) {
            task.wait("Waiting for your answer...");
            const choice = await askSameName(existing.name);
            if (!choice) { task.remove(); continue; }
            if (choice === "version") { await uploadVersion(existing, file, task); continue; }
        }
        const form = new FormData();
        form.append("file", file);
        if (folderId) form.append("folderId", folderId);
        // "Keep both" was already chosen, so there is no need to warn about identical content again
        if (existing) form.append("allowDuplicate", "true");
        try {
            await send("/files/upload", form, task.progress);
            task.done();
        } catch (e) {
            if (e.status !== 409) { task.fail(e.message); continue; }
            task.wait("Waiting for your answer...");
            const again = await confirmDialog({ title: "Duplicate file", message: `${e.message}. Upload it anyway?`, confirmLabel: "Upload anyway" });
            if (!again) { task.remove(); continue; }
            form.append("allowDuplicate", "true");
            try { await send("/files/upload", form, task.progress); task.done(); }
            catch (second) { task.fail(second.message); }
        }
    }
    refresh();
}

// ---------- version history ----------

function openVersions(file) {
    const list = h("div", { class: "access versions" });
    const load = async () => {
        const versions = await api(`/files/${file.id}/versions`).catch(e => { toast(e.message, "error"); return []; });
        list.replaceChildren(...versions.map(v => h("div", { class: "version-row" },
            h("div", {},
                h("b", {}, `Version ${v.version}`),
                h("small", { class: "muted" }, `${fmtDate(v.uploadedAt)} · ${fmtSize(v.size)}`)),
            v.current ? h("span", { class: "badge" }, "Current") : h("div", { class: "row" },
                h("a", { class: "link", href: `/api/files/${file.id}/versions/${v.id}/download`, download: file.name }, "Download"),
                h("button", { class: "link", type: "button", onclick: async () => {
                    if (await act(() => api(`/files/${file.id}/versions/${v.id}/restore`, { method: "POST" }), `Version ${v.version} restored`)) {
                        load();
                        refresh();
                    }
                } }, "Restore")))));
    };
    const input = h("input", { type: "file", accept: `.${file.name.split(".").pop()}`, hidden: true });
    input.addEventListener("change", async () => {
        const chosen = input.files[0];
        input.value = "";
        if (!chosen) return;
        if (chosen.size > MAX_BYTES) { toast(`${chosen.name}: files can be at most ${fmtSize(MAX_BYTES)}`, "error"); return; }
        if (await uploadVersion(file, chosen)) { load(); refresh(); }
    });
    modal({
        title: `Versions of "${file.name}"`,
        content: h("div", {},
            h("p", { class: "muted" }, "The 3 newest versions are kept. Older versions count towards your storage."),
            list, input,
            h("button", { class: "btn btn-ghost", type: "button", style: "margin-top:14px", onclick: () => input.click() },
                icon("upload"), "Upload new version")),
    });
    load();
}

const versionTag = file => file.permission === "OWNER" && file.version > 1 && h("button", {
    class: "badge version-tag", type: "button", title: "Version history", onclick: () => openVersions(file),
}, `v${file.version}`);

// ---------- side panel (storage) ----------

function donut(stats) {
    const radius = 78;
    const circumference = 2 * Math.PI * radius;
    const parts = stats.breakdown.map(b => ({ key: b.key, bytes: b.bytes }));
    parts.push({ key: "trash", bytes: stats.trashBytes }, { key: "versions", bytes: stats.versionBytes });
    const total = stats.quotaBytes;
    let offset = 0;
    const NS = "http://www.w3.org/2000/svg";
    const svg = document.createElementNS(NS, "svg");
    svg.setAttribute("viewBox", "0 0 200 200");
    const ring = (color, start, length) => {
        const c = document.createElementNS(NS, "circle");
        c.setAttribute("cx", 100); c.setAttribute("cy", 100); c.setAttribute("r", radius);
        c.setAttribute("fill", "none"); c.style.stroke = color; c.setAttribute("stroke-width", 22);
        c.setAttribute("stroke-dasharray", `${length} ${circumference - length}`);
        c.setAttribute("stroke-dashoffset", -start);
        svg.append(c);
    };
    ring("var(--ring)", 0, circumference);
    for (const part of parts) {
        const length = Math.max(part.bytes / total * circumference, part.bytes > 0 ? 3 : 0);
        if (length > 0) ring(SEGMENT_COLORS[part.key], offset, length);
        offset += length;
    }
    return svg;
}

let shownStats = "";

function renderSide() {
    const stats = state.stats;
    if (!stats) return;
    const signature = JSON.stringify(stats);
    if (signature === shownStats) return;
    const firstTime = shownStats === "";
    shownStats = signature;
    sideEl.classList.toggle("first-paint", firstTime);
    const remainingPct = Math.max(0, 100 - stats.usedPercent);

    const rows = [
        ...stats.breakdown.map(b => [b.key, b.label, b.bytes]),
        ["trash", "Trash", stats.trashBytes],
        ...(stats.versionBytes ? [["versions", "Old versions", stats.versionBytes]] : []),
    ];

    sideEl.replaceChildren(
        h("section", { class: "card" },
            h("h2", {}, "Storage", h("a", { onclick: () => go("files") }, "View details")),
            h("div", { class: "donut" }, donut(stats),
                h("div", { class: "center" }, h("b", {}, fmtSize(stats.remainingBytes)), h("small", {}, "Available"))),
            h("div", { class: "legend" }, rows.map(([key, label, bytes]) =>
                h("div", {}, h("i", { style: `background:${SEGMENT_COLORS[key]}` }), h("span", {}, label), h("em", {}, fmtSize(bytes)))))),
        h("section", { class: "card" },
            h("div", { class: "avail" }, h("h2", {}, "Available storage"), h("b", {}, `${Math.round(remainingPct)}%`)),
            h("div", { class: "segbar" },
                h("i", { style: `flex:${Math.max(stats.usedPercent, 1)};background:var(--aqua)` }),
                h("i", { style: `flex:${Math.max(remainingPct, 1)};background:#fb8a8a` })),
            h("p", {}, `${fmtSize(stats.usedBytes)} used of ${fmtSize(stats.quotaBytes)}`),
            h("div", { class: "stat-row" },
                h("div", { class: "stat" }, h("b", {}, stats.totalFiles), h("small", {}, "Total files")),
                h("div", { class: "stat" }, h("b", {}, stats.sharedByMe), h("small", {}, "Shared by me")),
                h("div", { class: "stat" }, h("b", {}, stats.sharedWithMe), h("small", {}, "Shared with me")),
                h("div", { class: "stat" }, h("b", {}, stats.trashFiles), h("small", {}, "In trash"))),
            h("div", { style: "margin-top:16px" },
                h("button", { class: "btn btn-black", onclick: () => go("trash") }, "Free up space"))));

    document.getElementById("sideStorage").replaceChildren(
        h("b", {}, `${fmtSize(stats.usedBytes)} used`),
        h("small", {}, `${Math.round(stats.usedPercent)}% used - ${fmtSize(stats.remainingBytes)} free`),
        h("div", { class: "bar" }, h("i", { style: `width:${Math.max(stats.usedPercent, 2)}%` })));
}

async function loadStats() {
    try {
        state.stats = await api("/storage");
        remember("cv-stats", state.stats);
        renderSide();
    } catch (error) {
        console.error(error);
    }
}

// ---------- views ----------

const views = { dashboard, files, starred, shared, recent, trash, profile };

async function dashboard() {
    const [recentFiles, folders] = await Promise.all([api("/files/recent?limit=12"), api("/folders")]);
    const stats = state.stats || await api("/storage");
    const root = h("div", {});

    root.append(h("div", { class: "section-title" }, "Overview"),
        h("div", { class: "cat-grid" }, stats.breakdown.map(b =>
            h("button", { class: `cat ${b.key}`, onclick: () => { state.kind = b.key; kindEl.value = b.key; go("files", true); } },
                icon(b.key === "images" ? "image" : b.key === "other" ? "grid" : "file"),
                h("div", {}, h("h3", {}, b.label), h("small", {}, h("span", {}, `${b.count} ${b.count === 1 ? "file" : "files"}`), h("span", {}, fmtSize(b.bytes))))))));

    root.append(h("div", { class: "section-title" }, "Quick access", h("a", { class: "link", onclick: () => go("recent") }, "See all")));
    root.append(recentFiles.length
        ? h("div", { class: "quick" }, recentFiles.slice(0, 4).map(f =>
            withMenu(h("button", { class: "qcard", onclick: () => previewFile(f) },
                h("div", { class: "pic" }, thumbInto(f)),
                h("div", { class: "cap" }, icon(f.kind === "images" ? "image" : "file"), h("span", {}, f.name))), f)))
        : empty("upload", "Upload your first file to see it here"));

    const listing = h("div", { class: "panel" },
        h("div", { class: "section-title" }, "Recently uploaded"),
        recentFiles.length ? recentFiles.slice(0, 5).map(f => withMenu(h("div", { class: "list-row" },
            fileThumb(f),
            h("div", { class: "meta" }, h("b", {}, f.name), h("small", {}, timeAgo(f.createdAt))),
            h("span", { class: "muted" }, fmtSize(f.size))), f)) : h("div", { class: "muted" }, "Nothing uploaded yet"));

    const manager = h("div", { class: "panel" },
        h("div", { class: "section-title" }, "File manager",
            h("button", { class: "ibtn", title: "New folder", onclick: () => createFolder() }, icon("plus"))),
        folders.length
            ? h("div", { class: "mini-folders" }, folders.slice(0, 4).map(f =>
                h("button", { class: "mini-folder", onclick: () => { state.folderId = f.id; go("files", true); } },
                    icon("folder"), h("b", {}, f.name), h("small", {}, `${f.fileCount} ${f.fileCount === 1 ? "file" : "files"}`))))
            : h("p", { class: "muted", style: "margin:14px 0" }, "No folders yet. Create one to organise your files."),
        h("button", { class: "btn btn-ghost", style: "width:100%", onclick: () => go("files") }, "Open file manager"));

    root.append(h("div", { class: "two-col", style: "margin-top:28px" }, listing, manager));
    return root;
}

function thumbInto(file) {
    const holder = h("div", { style: "display:contents" }, icon(file.kind === "images" ? "image" : "file"));
    if (file.kind === "images" || file.kind === "pdf") showPicture(holder, `/api/files/${file.id}/thumbnail?v=${file.version}`);
    return holder;
}

async function createFolder() {
    const name = await promptDialog({ title: "New folder", label: "Folder name", confirmLabel: "Create" });
    if (name && await act(() => api("/folders", { method: "POST", json: { name } }), "Folder created")) refresh();
}

async function files() {
    const searching = state.q.trim() !== "";
    const filtering = state.kind !== "";
    const atRoot = state.folderId == null && !searching && !filtering;
    const params = new URLSearchParams({ sort: state.sort, dir: state.dir });
    if (searching) params.set("q", state.q.trim());
    if (filtering) { params.set("kind", state.kind); params.set("all", "true"); }
    if (state.folderId != null) params.set("folderId", state.folderId);

    const [list, folders] = await Promise.all([api(`/files?${params}`), api("/folders")]);
    state.folders = folders;
    const current = folders.find(f => f.id === state.folderId);
    if (state.folderId != null && !current) { state.folderId = null; return files(); }

    const root = h("div", {});
    const crumbs = h("div", { class: "crumbs" },
        h("button", { onclick: () => { state.folderId = null; clearFilters(); render(); } }, "My Files"),
        current && ["/", h("span", {}, current.name)],
        searching && ["/", h("span", {}, `Search: "${state.q.trim()}"`)],
        filtering && ["/", h("span", {}, kindEl.options[kindEl.selectedIndex].text)]);

    root.append(h("div", { class: "page-head" },
        h("div", {}, h("h1", {}, current ? current.name : "My Files"), crumbs),
        h("div", { class: "row" },
            h("button", { class: "btn btn-ghost", onclick: createFolder }, icon("plus"), "New folder"),
            h("button", { class: "btn btn-primary", onclick: () => picker.click() }, icon("upload"), "Upload"))));

    const sortSelect = h("select", { class: "select", "aria-label": "Sort by", onchange: e => { state.sort = e.target.value; state.dir = e.target.value === "name" ? "asc" : "desc"; render(); } },
        [["date", "Sort by date"], ["name", "Sort by name"], ["size", "Sort by size"]].map(([v, l]) => h("option", { value: v, selected: state.sort === v }, l)));
    root.append(h("div", { class: "toolbar" }, sortSelect,
        h("button", { class: "btn btn-ghost", style: "height:40px", title: "Reverse order", onclick: () => { state.dir = state.dir === "asc" ? "desc" : "asc"; render(); } },
            icon("sort"), state.dir === "asc" ? "Ascending" : "Descending"),
        h("span", { class: "muted" }, `${list.length} file${list.length === 1 ? "" : "s"}`)));

    if (atRoot && folders.length) {
        root.append(h("div", { class: "folder-grid" }, folders.map(f =>
            onRightClick(h("div", { class: "folder", tabindex: "0", role: "button", onclick: () => { state.folderId = f.id; render(); },
                onkeydown: e => { if (e.key === "Enter") { state.folderId = f.id; render(); } } },
                icon("folder"),
                h("div", { class: "meta" }, h("b", {}, f.name), h("small", { class: "muted" }, `${f.fileCount} ${f.fileCount === 1 ? "file" : "files"}`)),
                h("div", { class: "acts", onclick: e => e.stopPropagation() },
                    ibtn("edit", "Rename folder", () => renameFolder(f)),
                    ibtn("trash", "Delete folder", () => deleteFolder(f), "danger"))), () => [
                { label: "Open", icon: "folder", run: () => { state.folderId = f.id; render(); } },
                { label: "Rename", icon: "edit", run: () => renameFolder(f) },
                { label: "Delete", icon: "trash", danger: true, run: () => deleteFolder(f) },
            ]))));
    }

    if (!list.length) {
        root.append(empty("folder", searching || filtering ? "No files match your search" : "No files here yet. Upload a file or drop it on this page."));
        return root;
    }

    root.append(...fileTable(list));
    return root;
}

function starButton(file) {
    const button = ibtn("star", file.starred ? "Remove star" : "Add star", async () => {
        const next = !file.starred;
        if (!await act(() => api(`/files/${file.id}/star`, { method: "PATCH", json: { starred: next } }))) return;
        file.starred = next;
        button.classList.toggle("on", next);
        button.title = next ? "Remove star" : "Add star";
        button.setAttribute("aria-label", button.title);
        if (state.view === "starred") render(); // the file leaves this page
    }, file.starred ? "star on" : "star");
    return button;
}

// ---------- list / grid layout ----------

const savedLayout = () => localStorage.getItem("cv-layout") === "grid" ? "grid" : "list";

function applyLayout() {
    const grid = savedLayout() === "grid";
    document.querySelectorAll(".mine-table").forEach(t => t.classList.toggle("grid", grid));
    document.querySelectorAll(".layout-switch button").forEach(b => {
        const on = b.dataset.layout === savedLayout();
        b.classList.toggle("active", on);
        b.setAttribute("aria-pressed", on);
    });
}

/** Changes only CSS classes, so switching does not redraw or reload anything. */
function setLayout(layout) {
    localStorage.setItem("cv-layout", layout);
    if (document.startViewTransition) document.startViewTransition(applyLayout);
    else applyLayout();
}

const layoutSwitch = () => h("div", { class: "layout-switch", role: "group", "aria-label": "Layout" },
    [["list", "List view"], ["grid", "Grid view"]].map(([key, label]) => h("button", {
        type: "button", "data-layout": key, title: label, "aria-label": label, "aria-pressed": savedLayout() === key,
        class: savedLayout() === key ? "active" : "", onclick: () => setLayout(key),
    }, icon(key))));

/** A table of files with tick boxes. Returns the bulk action bar and the table. */
function fileTable(list) {
    const selected = new Map();
    let selecting = false;
    let table;
    const bar = h("div", {});
    const boxes = [];
    const all = h("input", { type: "checkbox", "aria-label": "Select all files" });

    // The bar's elements are created once and then only shown, hidden or re-labelled,
    // so ticking more files changes the number without redrawing (and blinking) the buttons.
    const selectedIds = () => [...selected.keys()];
    const switcher = layoutSwitch();
    const startButton = h("button", { class: "btn btn-ghost", type: "button", onclick: () => setMode(true) }, "Select files");
    const label = h("b", {});
    const zipButton = h("button", { class: "btn btn-ghost", type: "button", onclick: () => downloadZip(selectedIds()) }, icon("download"), "Download ZIP");
    const moveButton = h("button", { class: "btn btn-ghost", type: "button", onclick: () => moveMany(selectedIds()) }, icon("move"), "Move");
    const deleteButton = h("button", { class: "btn btn-danger", type: "button", onclick: () => trashMany(selectedIds()) }, icon("trash"), "Delete");
    const cancelButton = h("button", { class: "link cancel", type: "button", onclick: () => setMode(false) }, "Cancel");

    const redraw = () => {
        const chosen = [...selected.values()];
        const some = chosen.length > 0;
        table.classList.toggle("selecting", selecting);
        all.checked = chosen.length === list.length;
        all.indeterminate = some && chosen.length < list.length;

        const mode = selecting ? "bulk-bar" : "select-row";
        if (bar.className !== mode) { // only when entering or leaving selection mode
            bar.className = mode;
            bar.replaceChildren(...(selecting ? [label, zipButton, moveButton, deleteButton, cancelButton, switcher] : [switcher, startButton]));
        }
        label.textContent = some ? `${chosen.length} selected` : "Select files";
        const owned = chosen.every(f => f.permission === "OWNER");
        zipButton.classList.toggle("hidden", !(some && chosen.every(f => can(f, "DOWNLOAD"))));
        moveButton.classList.toggle("hidden", !(some && owned));
        deleteButton.classList.toggle("hidden", !(some && owned));
    };
    const setMode = on => {
        selecting = on;
        if (!on) setAll(false); else redraw();
    };
    const toggle = (file, box, row) => {
        if (box.checked) selected.set(file.id, file); else selected.delete(file.id);
        row.classList.toggle("selected", box.checked);
    };
    const setAll = on => {
        boxes.forEach(({ file, box, row }) => { box.checked = on; toggle(file, box, row); });
        redraw();
    };
    all.addEventListener("change", () => setAll(all.checked));

    const rows = list.map(f => {
        const box = h("input", { type: "checkbox", "aria-label": `Select ${f.name}` });
        const row = h("div", { class: "tr mine" },
            box,
            h("div", { class: "name" }, fileThumb(f),
                h("div", { class: "title" },
                    h("b", { title: f.name, onclick: () => previewFile(f) }, f.name),
                    f.snippet && h("small", { class: "snippet", title: f.snippet }, `…${f.snippet}…`)),
                versionTag(f),
                f.permission !== "OWNER" && h("span", { class: "badge shared-pill" }, `From ${f.ownerName}`),
                f.sharedCount > 0 && h("span", { class: "badge shared-pill" }, "Shared")),
            h("span", { class: "muted" }, f.type),
            h("span", {}, fmtSize(f.size)),
            h("span", {}, fmtDate(f.createdAt)),
            fileActions(f));
        box.addEventListener("change", () => { toggle(f, box, row); redraw(); });
        // while selecting, a click anywhere on the row ticks it
        row.addEventListener("click", event => {
            if (!selecting || event.target === box || event.target.closest("button")) return;
            event.stopPropagation();
            box.checked = !box.checked;
            toggle(f, box, row);
            redraw();
        }, true);
        boxes.push({ file: f, box, row });
        // the picture is large in grid view, so clicking it opens the file
        row.querySelector(".thumb").addEventListener("click", () => previewFile(f));
        onRightClick(row, () => fileMenu(f, row.querySelector(".ibtn.star")));
        return row;
    });

    table = h("div", { class: `table mine-table ${savedLayout() === "grid" ? "grid" : ""}` },
        h("div", { class: "tr mine th" }, all, h("span", {}, "Name"), h("span", {}, "Type"), h("span", {}, "Size"), h("span", {}, "Uploaded"), h("span", {})),
        rows);
    redraw();
    return [bar, table];
}

async function downloadZip(ids) {
    toast("Preparing your ZIP...");
    await act(async () => {
        const blob = await api("/files/bulk/download", { method: "POST", json: { ids }, blob: true });
        const url = URL.createObjectURL(blob);
        const link = h("a", { href: url, download: "cloudvault-files.zip" });
        document.body.append(link);
        link.click();
        link.remove();
        URL.revokeObjectURL(url);
    });
    loadStats();
}

async function trashMany(ids) {
    const ok = await confirmDialog({
        title: "Move to trash?", message: `${ids.length} file(s) will be moved to the trash. You can restore them from there.`,
        confirmLabel: "Move to trash", danger: true,
    });
    if (ok && await act(() => api("/files/bulk/trash", { method: "POST", json: { ids } }), "Moved to trash")) refresh();
}

async function moveMany(ids) {
    const folders = await api("/folders");
    const select = h("select", { class: "input" },
        h("option", { value: "" }, "My Files (no folder)"),
        folders.map(f => h("option", { value: f.id }, f.name)));
    modal({
        title: `Move ${ids.length} file(s)`,
        content: h("div", { class: "field" }, h("label", {}, "Move to"), select),
        buttons: [
            { label: "Cancel", kind: "ghost" },
            {
                label: "Move", kind: "primary", onClick: async () => {
                    const ok = await act(() => api("/files/bulk/move", {
                        method: "POST", json: { ids, folderId: select.value ? Number(select.value) : null },
                    }), "Files moved");
                    if (!ok) return false;
                    refresh();
                },
            },
        ],
    });
}

async function starred() {
    const list = await api("/files/starred");
    const root = h("div", {}, h("div", { class: "page-head" }, h("div", {}, h("h1", {}, "Starred"),
        h("div", { class: "crumbs" }, "Your favourite files"))));
    if (!list.length) { root.append(empty("star", "Click the star next to a file to keep it here")); return root; }
    root.append(...fileTable(list));
    return root;
}

// ---------- notifications ----------

async function loadNotifications() {
    try {
        const data = await api("/notifications");
        const bell = document.getElementById("bell");
        let badge = bell.querySelector(".bell-count");
        const text = data.unread > 9 ? "9+" : String(data.unread);
        if (!data.unread) badge?.remove();
        else if (!badge) bell.append(h("span", { class: "bell-count" }, text));
        else if (badge.textContent !== text) badge.textContent = text;
        bell.title = data.unread ? `${data.unread} new notification(s)` : "Notifications";
        return data;
    } catch (error) {
        console.error(error);
        return null;
    }
}

async function openNotifications() {
    const data = await loadNotifications();
    if (!data) { toast("Could not load notifications", "error"); return; }
    let dialog;
    const leave = (view, after) => { dialog.close(); if (view === "shared") state.sharedTab = "with"; go(view); after?.(); };
    dialog = modal({
        title: "Notifications",
        content: h("div", {},
            data.items.length
                ? data.items.map(n => h("button", { class: `note ${n.read ? "" : "unread"}`, type: "button", onclick: () => leave("shared") },
                    h("span", {}, n.message), h("small", { class: "muted" }, timeAgo(n.createdAt))))
                : h("p", { class: "muted" }, "No notifications yet"),
            h("button", { class: "link", type: "button", style: "margin-top:12px", onclick: () => leave("profile",
                () => setTimeout(() => document.getElementById("activity")?.scrollIntoView({ behavior: "smooth" }), 400)) }, "View activity history")),
    });
    if (data.unread) {
        await act(() => api("/notifications/read", { method: "POST" }));
        loadNotifications();
    }
}

async function renameFolder(folder) {
    const name = await promptDialog({ title: "Rename folder", label: "Folder name", value: folder.name });
    if (name && name !== folder.name && await act(() => api(`/folders/${folder.id}`, { method: "PATCH", json: { name } }), "Folder renamed")) render();
}

async function deleteFolder(folder) {
    const ok = await confirmDialog({
        title: "Delete folder?",
        message: `"${folder.name}" will be deleted. Its ${folder.fileCount} file(s) stay in My Files.`,
        confirmLabel: "Delete folder", danger: true,
    });
    if (ok && await act(() => api(`/folders/${folder.id}`, { method: "DELETE" }), "Folder deleted")) render();
}

async function shared() {
    const byMe = state.sharedTab === "by";
    const [withMe, byMeList] = await Promise.all([api("/files/shared"), api("/files/shared-by-me")]);
    const tab = (key, label, count) => h("button", {
        class: `tab ${state.sharedTab === key ? "active" : ""}`,
        onclick: () => { state.sharedTab = key; render(); },
    }, label, h("span", { class: "count" }, count));

    const root = h("div", {}, h("div", { class: "page-head" }, h("div", {}, h("h1", {}, "Shared"),
        h("div", { class: "crumbs" }, byMe ? "Files you have shared with other people" : "Files other people have shared with you"))));
    root.append(h("div", { class: "tabs" },
        tab("with", "Shared with me", withMe.length), tab("by", "Shared by me", byMeList.length)));

    if (!byMe) {
        if (!withMe.length) { root.append(empty("share", "Nothing has been shared with you yet")); return root; }
        root.append(h("div", { class: "table" },
            h("div", { class: "tr shared th" }, h("span", {}, "Name"), h("span", {}, "Owner"), h("span", {}, "Access"), h("span", {}, "Size"), h("span", {})),
            withMe.map(f => withMenu(h("div", { class: "tr shared" },
                h("div", { class: "name" }, fileThumb(f), h("b", { title: f.name, onclick: () => previewFile(f) }, f.name)),
                h("span", { title: f.ownerEmail }, f.ownerName),
                h("span", {}, h("span", { class: `badge ${f.permission}` }, PERMISSION_LABEL[f.permission])),
                h("span", {}, fmtSize(f.size)),
                h("div", { class: "acts" },
                    ibtn("eye", "Preview", () => previewFile(f)),
                    can(f, "DOWNLOAD") && ibtn("download", "Download", () => downloadFile(f)),
                    can(f, "RESHARE") && ibtn("share", "Share", () => openShare(f)),
                    ibtn("x", "Remove from my list", async () => {
                        if (await act(() => api(`/files/shares/${f.shareId}`, { method: "DELETE" }), "Removed")) refresh();
                    }, "danger"))), f))));
        return root;
    }

    if (!byMeList.length) { root.append(empty("share", "You have not shared any files yet")); return root; }
    root.append(h("div", { class: "table" },
        h("div", { class: "tr shared-out th" }, h("span", {}, "Name"), h("span", {}, "Shared with"), h("span", {}, "Access"), h("span", {}, "Shared"), h("span", {})),
        byMeList.map(s => h("div", { class: "tr shared-out" },
            h("div", { class: "name" }, fileThumb(s.file), h("b", { title: s.file.name, onclick: () => previewFile(s.file) }, s.file.name)),
            h("div", { class: "person", title: s.sharedWith.email }, avatar(s.sharedWith, 28), h("span", {}, s.sharedWith.userName)),
            h("span", {}, h("span", { class: `badge ${s.permission}` }, PERMISSION_LABEL[s.permission])),
            h("span", { class: "muted" }, timeAgo(s.createdAt)),
            h("div", { class: "acts" },
                ibtn("eye", "Preview", () => previewFile(s.file)),
                can(s.file, "RESHARE") && ibtn("share", "Manage sharing", () => openShare(s.file)),
                ibtn("x", "Stop sharing", async () => {
                    const ok = await confirmDialog({
                        title: "Stop sharing?", message: `${s.sharedWith.userName} will no longer be able to open "${s.file.name}".`,
                        confirmLabel: "Stop sharing", danger: true,
                    });
                    if (ok && await act(() => api(`/files/shares/${s.shareId}`, { method: "DELETE" }), "Sharing stopped")) refresh();
                }, "danger"))))));
    return root;
}

async function recent() {
    const list = await api("/files/recent?limit=24");
    const root = h("div", {}, h("div", { class: "page-head" }, h("div", {}, h("h1", {}, "Recent"),
        h("div", { class: "crumbs" }, "Your latest uploads"))));
    if (!list.length) { root.append(empty("clock", "Upload a file and it will show up here")); return root; }
    root.append(h("div", { class: "doc-grid" }, list.map(f =>
        withMenu(h("button", { class: "doc", onclick: () => previewFile(f), title: f.name },
            h("div", { class: "pic" }, thumbInto(f)),
            h("div", { class: "foot" },
                h("div", { class: "t" }, icon(f.kind === "images" ? "image" : "file", `k-${f.kind}`), h("span", {}, f.name)),
                h("small", {}, `Uploaded ${timeAgo(f.createdAt)}`))), f))));
    return root;
}

/** Whole days until a trashed file is deleted automatically. */
const daysLeft = f => Math.max(0, Math.ceil((new Date(f.purgeAt) - Date.now()) / 86400000));

async function trash() {
    const list = await api("/files/trash");
    const root = h("div", {}, h("div", { class: "page-head" },
        h("div", {}, h("h1", {}, "Trash"), h("div", { class: "crumbs" }, "Deleted files are kept for 30 days, then removed automatically. You can restore them until then.")),
        list.length > 0 && h("button", { class: "btn btn-danger", onclick: async () => {
            const ok = await confirmDialog({ title: "Empty trash?", message: `${list.length} file(s) will be deleted permanently. This cannot be undone.`, confirmLabel: "Empty trash", danger: true });
            if (!ok) return;
            for (const f of list) await act(() => api(`/files/${f.id}/permanent`, { method: "DELETE" }));
            toast("Trash emptied", "success");
            refresh();
        } }, icon("trash"), "Empty trash")));
    if (!list.length) { root.append(empty("trash", "Trash is empty")); return root; }

    root.append(h("div", { class: "table" },
        h("div", { class: "tr trash th" }, h("span", {}, "Name"), h("span", {}, "Size"), h("span", {}, "Deleted"), h("span", {})),
        list.map(f => h("div", { class: "tr trash" },
            h("div", { class: "name" }, fileThumb(f), h("b", { title: f.name }, f.name)),
            h("span", {}, fmtSize(f.size)),
            h("span", {}, fmtDate(f.deletedAt), h("small", { class: `days-left ${daysLeft(f) <= 3 ? "soon" : ""}` }, `${daysLeft(f)} day${daysLeft(f) === 1 ? "" : "s"} left`)),
            h("div", { class: "acts" },
                ibtn("restore", "Restore", async () => { if (await act(() => api(`/files/${f.id}/restore`, { method: "POST" }), "File restored")) refresh(); }),
                ibtn("trash", "Delete forever", async () => {
                    const ok = await confirmDialog({ title: "Delete forever?", message: `"${f.name}" will be deleted permanently. This cannot be undone.`, confirmLabel: "Delete forever", danger: true });
                    if (ok && await act(() => api(`/files/${f.id}/permanent`, { method: "DELETE" }), "Deleted permanently")) refresh();
                }, "danger"))))));
    return root;
}

async function profile() {
    const [me, activity] = await Promise.all([api("/profile"), api("/activity")]);
    state.profile = me;
    renderHeader();

    const photo = h("input", { type: "file", accept: ".jpg,.jpeg,.png", hidden: true, onchange: async e => {
        const file = e.target.files[0];
        e.target.value = "";
        if (!file) return;
        const blob = await cropPhoto(file);
        if (!blob) return;
        const form = new FormData();
        form.append("file", blob, "avatar.jpg");
        if (await act(() => api("/profile/avatar", { method: "POST", form }), "Profile photo updated")) {
            state.avatarV = Date.now();
            sessionStorage.setItem("cv-avatar-v", state.avatarV);
            render();
        }
    } });
    const removePhoto = async () => {
        const ok = await confirmDialog({
            title: "Remove profile photo?", message: "Your photo will be deleted and your initial will be shown instead.",
            confirmLabel: "Remove photo", danger: true,
        });
        if (ok && await act(() => api("/profile/avatar", { method: "DELETE" }), "Profile photo removed")) {
            state.avatarV = Date.now();
            sessionStorage.setItem("cv-avatar-v", state.avatarV);
            render();
        }
    };
    const nameInput = h("input", { class: "input", value: me.userName, maxlength: "50" });
    const current = h("input", { class: "input", type: "password", autocomplete: "current-password" });
    const next = h("input", { class: "input", type: "password", autocomplete: "new-password" });

    const root = h("div", {}, h("div", { class: "page-head" }, h("h1", {}, "Profile")));
    root.append(h("div", { class: "panel" },
        h("div", { class: "profile-head" }, avatar({ ...me, userName: me.userName }, 110),
            h("div", {}, h("h2", { style: "font-weight:600" }, me.userName), h("p", { class: "muted" }, me.email),
                h("p", { class: "muted" }, `Member since ${fmtDate(me.createdAt)}`),
                h("div", { class: "row", style: "margin-top:12px" },
                    h("button", { class: "btn btn-ghost", onclick: () => photo.click() }, icon("camera"), me.hasAvatar ? "Change photo" : "Add photo"),
                    me.hasAvatar && h("button", { class: "btn btn-danger", onclick: removePhoto }, icon("trash"), "Remove photo")),
                photo)),
        h("div", { class: "form-grid" },
            h("div", {}, h("div", { class: "field" }, h("label", {}, "Username"), nameInput),
                h("div", { class: "field" }, h("label", {}, "Email"), h("input", { class: "input", value: me.email, readonly: true })),
                h("button", { class: "btn btn-primary", onclick: async () => {
                    if (await act(() => api("/profile", { method: "PUT", json: { userName: nameInput.value } }), "Profile updated")) render();
                } }, "Save changes")),
            h("div", {}, h("div", { class: "field" }, h("label", {}, "Current password"), current),
                h("div", { class: "field" }, h("label", {}, "New password"), next),
                h("button", { class: "btn btn-ghost", onclick: async () => {
                    if (await act(() => api("/profile/password", { method: "PUT", json: { currentPassword: current.value, newPassword: next.value } }), "Password updated")) {
                        current.value = ""; next.value = "";
                    }
                } }, "Update password")))));

    root.append(h("div", { class: "section-title", id: "activity" }, "Activity history"),
        h("div", { class: "panel" }, activity.length
            ? activity.map(a => h("div", { class: "act-row" },
                h("span", {}, h("span", { class: `pill ${a.action}` }, a.action.replace("_", " "))),
                h("span", { class: "ellip", title: a.fileName }, a.fileName),
                h("span", { class: "ellip muted detail" }, a.details || ""),
                h("span", { class: "muted" }, timeAgo(a.createdAt))))
            : h("div", { class: "muted" }, "No activity yet")));
    return root;
}

// ---------- shell ----------

/** Small copies kept for this tab so a refresh can paint the header and storage at once. */
function remember(key, value) {
    try { sessionStorage.setItem(key, JSON.stringify(value)); } catch { /* storage unavailable */ }
}
function recall(key) {
    try { return JSON.parse(sessionStorage.getItem(key)); } catch { return null; }
}

let shownHeader = "";

function renderHeader() {
    const me = state.profile;
    if (!me) return;
    const signature = JSON.stringify([me.userName, me.email, me.hasAvatar, state.avatarV]);
    if (signature === shownHeader) return;
    shownHeader = signature;
    document.getElementById("userChip").replaceChildren(avatar(me, 44), h("div", {}, h("b", {}, me.userName), h("small", {}, me.email)));
}

const navButtons = new Map();

function renderNav() {
    if (!navButtons.size) {
        for (const [key, label, iconName] of NAV) {
            navButtons.set(key, h("button", { class: "tile", onclick: () => { state.folderId = null; clearFilters(); go(key); } },
                h("span", { class: "box" }, icon(iconName)), label));
        }
        document.getElementById("nav").replaceChildren(...navButtons.values());
    }
    navButtons.forEach((button, key) => button.classList.toggle("active", state.view === key));
}

function clearFilters() {
    state.q = ""; state.kind = "";
    searchEl.value = ""; kindEl.value = "";
}

function go(view, keepFilters = false) {
    if (!keepFilters && view !== "files") clearFilters();
    state.view = view;
    history.replaceState(null, "", `#${view}`);
    renderNav();
    render();
}

let shownPage = "";

/** Grey placeholder blocks, used only when there is nothing on screen yet. */
const skeleton = () => h("div", { class: "skeleton", "aria-label": "Loading" },
    h("i", { class: "title-line" }), h("i", {}), h("i", {}), h("i", {}));

async function render() {
    const token = ++renderToken;
    renderNav();
    if (!viewEl.firstChild) viewEl.replaceChildren(skeleton());
    const page = [state.view, state.folderId, state.sharedTab, state.kind].join("|");
    try {
        const node = await views[state.view]();
        if (token !== renderToken) return;
        // animate only when moving to another page; updating the same page swaps silently
        if (page !== shownPage) node.classList.add("view-enter");
        shownPage = page;
        viewEl.replaceChildren(node);
    } catch (error) {
        if (token === renderToken) viewEl.replaceChildren(empty("file", error.message));
    }
}

function refresh() {
    loadStats();
    render();
}

const picker = document.getElementById("picker");
picker.addEventListener("change", () => { uploadFiles([...picker.files]); picker.value = ""; });
document.getElementById("uploadBtn").addEventListener("click", () => picker.click());
document.getElementById("userChip").addEventListener("click", () => go("profile"));
document.getElementById("bell").addEventListener("click", openNotifications);

let searchTimer;
searchEl.addEventListener("input", () => {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => {
        state.q = searchEl.value;
        if (state.view !== "files") { state.view = "files"; history.replaceState(null, "", "#files"); }
        state.folderId = null;
        render();
    }, 250);
});
kindEl.addEventListener("change", () => {
    state.kind = kindEl.value;
    state.folderId = null;
    state.view = "files";
    render();
});

document.getElementById("logout").addEventListener("click", async event => {
    event.preventDefault();
    try { await api("/auth/logout", { method: "POST" }); } finally { sessionStorage.clear(); window.location.href = "/index.html"; }
});

// drag and drop upload
const dropNote = h("small", {});
const dropOverlay = h("div", { class: "drop-overlay", "aria-hidden": "true" },
    h("div", { class: "drop-card" }, icon("upload"), h("b", {}, "Drop to upload"), dropNote));
document.body.append(dropOverlay);

let dragDepth = 0;
const endDrag = () => { dragDepth = 0; dropOverlay.classList.remove("show"); };
window.addEventListener("dragenter", e => {
    if (!e.dataTransfer?.types.includes("Files")) return;
    dragDepth++;
    const folder = state.view === "files" && state.folders.find(f => f.id === state.folderId);
    dropNote.textContent = `Into ${folder ? folder.name : "My Files"} · PDF, DOCX, JPG or PNG, up to ${fmtSize(MAX_BYTES)}`;
    dropOverlay.classList.add("show");
});
window.addEventListener("dragleave", () => { if (--dragDepth <= 0) endDrag(); });
window.addEventListener("dragover", e => e.preventDefault());
window.addEventListener("drop", e => {
    e.preventDefault();
    endDrag();
    if (e.dataTransfer?.files.length) uploadFiles([...e.dataTransfer.files]);
});

// ---------- dark mode ----------

const themeButton = document.getElementById("themeBtn");
const isDark = () => document.documentElement.dataset.theme === "dark";

function showThemeButton() {
    const label = isDark() ? "Switch to light mode" : "Switch to dark mode";
    themeButton.replaceChildren(icon(isDark() ? "sun" : "moon"));
    themeButton.title = label;
    themeButton.setAttribute("aria-label", label);
}

function toggleTheme() {
    const apply = () => {
        if (isDark()) delete document.documentElement.dataset.theme;
        else document.documentElement.dataset.theme = "dark";
        localStorage.setItem("cv-theme", isDark() ? "dark" : "light");
        showThemeButton();
    };
    if (document.startViewTransition) document.startViewTransition(apply); // cross-fade the colours
    else apply();
}

themeButton.addEventListener("click", toggleTheme);
showThemeButton();

// ---------- quick search (Ctrl+K / Cmd+K) ----------

function quickSearch() {
    if (document.querySelector(".overlay:not(.leaving)")) return; // not on top of another dialog
    const open = key => () => { state.folderId = null; clearFilters(); go(key); };
    openPalette({
        commands: [
            { group: "Actions", label: "Upload a file", icon: "upload", run: () => picker.click() },
            { group: "Actions", label: "New folder", icon: "plus", run: () => createFolder() },
            { group: "Actions", label: isDark() ? "Switch to light mode" : "Switch to dark mode", icon: isDark() ? "sun" : "moon", run: toggleTheme },
            { group: "Actions", label: savedLayout() === "grid" ? "Show files as a list" : "Show files as a grid",
                icon: savedLayout() === "grid" ? "list" : "grid",
                run: () => { setLayout(savedLayout() === "grid" ? "list" : "grid"); if (state.view !== "files" && state.view !== "starred") open("files")(); } },
            ...NAV.map(([key, label, iconName]) => ({ group: "Go to", label, icon: iconName, run: open(key) })),
        ],
        search: async text => {
            const [list, folders] = await Promise.all([api(`/files?q=${encodeURIComponent(text)}`), api("/folders")]);
            return [
                ...list.slice(0, 7).map(f => ({
                    group: "Files", label: f.name, icon: f.kind === "images" ? "image" : "file",
                    hint: f.snippet ? `…${f.snippet}…` : f.permission === "OWNER" ? fmtSize(f.size) : `From ${f.ownerName}`,
                    run: () => previewFile(f),
                })),
                ...folders.filter(f => f.name.toLowerCase().includes(text.toLowerCase())).slice(0, 4).map(f => ({
                    group: "Folders", label: f.name, icon: "folder",
                    run: () => { clearFilters(); state.folderId = f.id; go("files"); },
                })),
            ];
        },
    });
}

const shortcut = document.getElementById("paletteBtn");
shortcut.textContent = /Mac|iPhone|iPad/.test(navigator.platform) ? "⌘K" : "Ctrl K";
shortcut.addEventListener("click", event => { event.preventDefault(); quickSearch(); });
document.addEventListener("keydown", event => {
    if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        quickSearch();
    }
});

(async function start() {
    const fromHash = location.hash.slice(1);
    if (views[fromHash]) state.view = fromHash;
    state.profile = recall("cv-profile");
    state.stats = recall("cv-stats");
    renderNav();
    renderHeader();
    renderSide();
    viewEl.replaceChildren(skeleton());
    try {
        state.profile = await api("/profile");
    } catch {
        return;
    }
    remember("cv-profile", state.profile);
    renderHeader();
    // the saved numbers may be old: refresh them before the dashboard uses them
    await loadStats();
    render();
    loadNotifications();
    setInterval(loadNotifications, 30000); // check for new shares every 30 seconds
})();
