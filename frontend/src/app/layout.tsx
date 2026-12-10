import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "PulseGrid — Offline-First Crisis Triage & Relief Coordination",
  description: "Resilient medical triage, SOP RAG assistant, and relief supply matching by Team Baki.",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en">
      <body className="min-h-screen antialiased">{children}</body>
    </html>
  );
}
