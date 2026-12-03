import { h, icon } from "./ui.js";

let current = null;

export function closeMenu() {
    current?.remove();
    current = null;
}

/** Shows a menu at the mouse position. items: [{ label, icon, run, danger }] */
export function showMenu(x, y, items) {
    closeMenu();
    const menu = h("div", { class: "ctx-menu", role: "menu" }, items.map(item =>
        h("button", {
            type: "button", role: "menuitem", class: item.danger ? "danger" : "",
            onclick: () => { closeMenu(); item.run(); },
        }, icon(item.icon), item.label)));
    document.body.append(menu);
    // keep it inside the window
    const { offsetWidth: width, offsetHeight: height } = menu;
    menu.style.left = `${Math.max(8, Math.min(x, window.innerWidth - width - 8))}px`;
    menu.style.top = `${Math.max(8, Math.min(y, window.innerHeight - height - 8))}px`;
    current = menu;
    menu.firstChild?.focus({ preventScroll: true });
}

/** Opens the menu on right-click of an element. getItems runs at click time. */
export function onRightClick(element, getItems) {
    element.addEventListener("contextmenu", event => {
        event.preventDefault();
        event.stopPropagation();
        showMenu(event.clientX, event.clientY, getItems());
    });
    return element;
}

document.addEventListener("mousedown", event => { if (current && !current.contains(event.target)) closeMenu(); });
window.addEventListener("scroll", closeMenu, true);
window.addEventListener("resize", closeMenu);
window.addEventListener("blur", closeMenu);
document.addEventListener("keydown", event => {
    if (!current) return;
    if (event.key === "Escape") { closeMenu(); return; }
    if (event.key !== "ArrowDown" && event.key !== "ArrowUp") return;
    event.preventDefault();
    const buttons = [...current.children];
    const step = event.key === "ArrowDown" ? 1 : -1;
    buttons[(buttons.indexOf(document.activeElement) + step + buttons.length) % buttons.length].focus();
});
