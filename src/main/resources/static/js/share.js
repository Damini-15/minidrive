import { fmtSize, fmtDate } from "./api.js";
import { h, icon } from "./ui.js";

// The token sits after "#", so the browser never puts it in server request logs for this page.
const token = encodeURIComponent(location.hash.slice(1));
const card = document.getElementById("card");

const show = (...nodes) => card.replaceChildren(...nodes.filter(Boolean));

async function request(path, options) {
    const response = await fetch(`/api/public/links/${token}${path}`, options);
    if (!response.ok) {
        const body = await response.json().catch(() => ({}));
        throw new Error(body.error || "Something went wrong");
    }
    return response;
}

/** Fetches the file and shows a preview (images and PDFs) with a download button. */
async function openFile(password) {
    const response = await request("/open", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ password }),
    });
    const header = response.headers.get("content-disposition") || "";
    const encoded = header.match(/filename\*=UTF-8''([^;]+)/i);
    const plain = header.match(/filename="([^"]*)"/i);
    const name = encoded ? decodeURIComponent(encoded[1]) : plain ? plain[1] : "file";
    const blob = await response.blob();
    const url = URL.createObjectURL(blob);

    let preview = null;
    if (blob.type.startsWith("image/")) preview = h("img", { class: "preview", src: url, alt: name });
    else if (blob.type === "application/pdf") preview = h("iframe", { class: "preview", src: url, title: name });

    show(h("h1", {}, name), h("p", { class: "muted" }, fmtSize(blob.size)), preview,
        h("a", { class: "btn btn-primary", href: url, download: name }, icon("download"), "Download"));
}

async function start() {
    if (!token) throw new Error("This link is not valid or has expired");
    const info = await (await request("")).json();
    const error = h("p", { class: "error" });
    const password = info.passwordRequired
        ? h("input", { class: "input", type: "password", placeholder: "Enter password", required: true, "aria-label": "Password" })
        : null;
    const button = h("button", { class: "btn btn-primary", type: "submit" }, "Open file");

    const form = h("form", { onsubmit: async event => {
        event.preventDefault();
        button.disabled = true;
        error.textContent = "";
        try {
            await openFile(password ? password.value : "");
        } catch (e) {
            error.textContent = e.message;
            button.disabled = false;
        }
    } }, password, button);
    if (!password) form.style.justifyContent = "center";

    show(icon("file"),
        h("h1", {}, info.name || "A password-protected file was shared with you"),
        h("p", { class: "muted" }, `${info.size != null ? fmtSize(info.size) + " · " : ""}Link expires ${fmtDate(info.expiresAt)}`),
        form, error);
}

start().catch(e => show(h("h1", {}, e.message)));
