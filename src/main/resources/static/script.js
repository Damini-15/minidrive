
const API = "/api";

// LOGIN
const loginForm = document.getElementById("loginForm");

if (loginForm) {
    loginForm.addEventListener("submit", async (event) => {
        event.preventDefault();

        const email = document.getElementById("email").value.trim();
        const password = document.getElementById("password").value;

        // shows a message inside the form instead of a browser pop-up
        const showError = message => {
            let box = loginForm.querySelector(".form-error");
            if (!box) {
                box = document.createElement("p");
                box.className = "form-error";
                box.setAttribute("role", "alert");
                loginForm.prepend(box);
            }
            box.textContent = message;
        };

        try {
            const response = await fetch(`${API}/auth/login`, {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                credentials: "include",
                body: JSON.stringify({ email, password })
            });

            if (!response.ok) {
                showError("Login failed. Check your email and password.");
                return;
            }

            sessionStorage.clear(); // never show a previous account's saved header
            window.location.href = "/dashboard.html";
        } catch (error) {
            showError("Could not connect to the backend. Make sure Spring Boot is running.");
            console.error(error);
        }
    });
}
