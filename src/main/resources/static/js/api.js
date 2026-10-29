export async function api(path, { method = "GET", json, form, blob = false } = {}) {
    const options = { method, credentials: "include", headers: {} };
    if (json !== undefined) {
        options.headers["Content-Type"] = "application/json";
        options.body = JSON.stringify(json);
    }
    if (form) options.body = form;

    const response = await fetch(`/api${path}`, options);
    const type = response.headers.get("content-type") || "";

    if (!response.ok) {
        let message = "Something went wrong";
        if (type.includes("json")) {
            message = (await response.json()).error || message;
        } else if (response.status === 401 || response.status === 403) {
            window.location.href = "/login.html";
            throw new Error("Please sign in again");
        }
        const error = new Error(message);
        error.status = response.status;
        throw error;
    }

    if (blob) return response.blob();
    return type.includes("json") ? response.json() : response.text();
}

export function fmtSize(bytes) {
    if (bytes == null) return "-";
    const units = ["B", "KB", "MB", "GB", "TB"];
    let value = bytes;
    let unit = 0;
    while (value >= 1024 && unit < units.length - 1) {
        value /= 1024;
        unit++;
    }
    const digits = unit === 0 || value >= 100 ? 0 : 1;
    return `${value.toFixed(digits)} ${units[unit]}`;
}

export function fmtDate(iso) {
    if (!iso) return "-";
    return new Date(iso).toLocaleDateString(undefined, { day: "numeric", month: "short", year: "numeric" });
}

export function timeAgo(iso) {
    if (!iso) return "";
    const seconds = Math.max(0, (Date.now() - new Date(iso).getTime()) / 1000);
    if (seconds < 60) return "just now";
    if (seconds < 3600) return `${Math.floor(seconds / 60)} min ago`;
    if (seconds < 86400) return `${Math.floor(seconds / 3600)} h ago`;
    if (seconds < 86400 * 7) return `${Math.floor(seconds / 86400)} d ago`;
    return fmtDate(iso);
}
