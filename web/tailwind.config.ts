import type { Config } from "tailwindcss";

export default {
  content: ["./index.html", "./src/**/*.{vue,js,ts,jsx,tsx}"],
  theme: {
    extend: {
      colors: {
        canvas: "#f3f4ef",
        ink: "#17201c",
        moss: {
          50: "#f2f7f3",
          100: "#e2ede5",
          400: "#6f9f80",
          500: "#4f8464",
          600: "#3c6b50",
          700: "#305a43",
          900: "#1e3829",
        },
      },
      boxShadow: {
        soft: "0 18px 55px -28px rgba(23, 32, 28, 0.32)",
        float: "0 24px 70px -30px rgba(23, 32, 28, 0.52)",
      },
      fontFamily: {
        sans: [
          "-apple-system",
          "BlinkMacSystemFont",
          "SF Pro Display",
          "Segoe UI",
          "sans-serif",
        ],
      },
    },
  },
  plugins: [],
} satisfies Config;

