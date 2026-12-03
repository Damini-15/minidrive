import { h, icon } from "./ui.js";

/** POSTs a form like api(), but reports how much has been sent. fetch() cannot do that. */
export function send(path, form, onProgress) {
    return new Promise((resolve, reject) => {
        const request = new XMLHttpRequest();
        request.open("POST", `/api${path}`);
        request.withCredentials = true;
        request.upload.onprogress = event => { if (event.lengthComputable) onProgress(event.loaded / event.total); };
        request.onerror = () => reject(new Error("Could not reach the server"));
        request.onload = () => {
            let body = null;
            try { body = JSON.parse(request.responseText); } catch { /* not JSON */ }
            if (request.status >= 200 && request.status < 300) { resolve(body); return; }
            if (!body && (request.status === 401 || request.status === 403)) window.location.href = "/login.html";
            const error = new Error(body?.error || "Upload failed");
            error.status = request.status;
            reject(error);
        };
        request.send(form);
    });
}

let panel, list, title, closeTimer;
const rows = new Set();

function summarise() {
    const busy = [...rows].filter(r => r.state === "busy").length;
    const failed = [...rows].filter(r => r.state === "failed").length;
    const finished = [...rows].filter(r => r.state === "done").length;
    title.textContent = busy ? `Uploading ${busy} file${busy === 1 ? "" : "s"}`
        : failed ? `${finished} uploaded, ${failed} not uploaded` : `${finished} upload${finished === 1 ? "" : "s"} complete`;
    clearTimeout(closeTimer);
    if (!busy && !failed) closeTimer = setTimeout(close, 5000); // failures stay until closed by hand
    if (!rows.size) close();
}

function close() {
    clearTimeout(closeTimer);
    panel?.remove();
    panel = null;
    rows.clear();
}

function open() {
    if (panel) return;
    title = h("b", {});
    list = h("div", { class: "up-list" });
    panel = h("section", { class: "uploads", "aria-label": "Uploads" },
        h("header", {}, title, h("button", { class: "ibtn", type: "button", "aria-label": "Close uploads", onclick: close }, icon("x"))),
        list);
    // lives with the toasts so the two never cover each other
    document.getElementById("toasts").append(panel);
}

/** Adds one line to the upload panel and returns the handles that update it. */
export function uploadTask(name) {
    open();
    const bar = h("i", {});
    const note = h("small", {}, "Waiting...");
    const percent = h("em", {});
    const el = h("div", { class: "up-row" },
        h("div", { class: "up-top" }, h("span", { title: name }, name), percent),
        h("div", { class: "up-bar" }, bar), note);
    const row = { state: "busy" };
    rows.add(row);
    list.append(el);
    summarise();

    const set = (state, text) => {
        row.state = state;
        el.className = `up-row ${state}`;
        note.textContent = text;
        if (panel) summarise();
    };
    return {
        progress(fraction) {
            const value = Math.round(fraction * 100);
            bar.style.width = `${value}%`;
            percent.textContent = `${value}%`;
            // once every byte has left the browser, the server still has to store it
            set("busy", value >= 100 ? "Saving to cloud..." : "Uploading...");
        },
        done(text = "Uploaded") { bar.style.width = "100%"; percent.textContent = "✓"; set("done", text); },
        fail(text) { bar.style.width = "100%"; percent.textContent = "!"; set("failed", text); },
        wait(text) { set("busy", text); },
        remove() { rows.delete(row); el.remove(); if (panel) summarise(); },
    };
}
