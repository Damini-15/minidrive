
const API = "/api";

// LOGIN
const loginForm = document.getElementById("loginForm");

if (loginForm) {
    loginForm.addEventListener("submit", async (event) => {
        event.preventDefault();

        const email = document.getElementById("email").value.trim();
        const password = document.getElementById("password").value;

        try {
            const response = await fetch(`${API}/auth/login`, {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                credentials: "include",
                body: JSON.stringify({ email, password })
            });

            if (!response.ok) {
                alert("Login failed. Check your email and password.");
                return;
            }

            window.location.href = "/dashboard.html";
        } catch (error) {
            alert("Could not connect to the backend. Make sure Spring Boot is running.");
            console.error(error);
        }
    });
}
