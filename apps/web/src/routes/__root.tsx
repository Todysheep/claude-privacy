import type { QueryClient } from "@tanstack/react-query";
import { HeadContent, Outlet, createRootRouteWithContext } from "@tanstack/react-router";
import { ThemeProvider } from "next-themes";
import { useEffect } from "react";

import { Toaster } from "@claude-privacy/ui/components/sonner";

import { Header } from "#src/components/header.tsx";

interface RouterContext {
  queryClient: QueryClient;
}

function RootLayout() {
  useEffect(() => {
    const viewport = window.visualViewport;
    let frame = 0;
    const revealInput = () => {
      cancelAnimationFrame(frame);
      frame = requestAnimationFrame(() => {
        const field = document.activeElement;
        if (
          !(field instanceof HTMLElement) ||
          window.innerWidth >= 900 ||
          !field.matches(
            'input:not([type="radio"], [type="checkbox"]), textarea, [contenteditable="true"]',
          )
        )
          return;
        const top = viewport?.offsetTop ?? 0;
        const bottom = top + (viewport?.height ?? window.innerHeight);
        const rect = field.getBoundingClientRect();
        if (rect.top < top + 8 || rect.bottom > bottom - 8)
          field.scrollIntoView({ block: "center", behavior: "instant" });
      });
    };
    // Android WebViews can resize only the visual viewport while the IME animates.
    document.addEventListener("focusin", revealInput);
    window.addEventListener("resize", revealInput);
    viewport?.addEventListener("resize", revealInput);
    return () => {
      cancelAnimationFrame(frame);
      document.removeEventListener("focusin", revealInput);
      window.removeEventListener("resize", revealInput);
      viewport?.removeEventListener("resize", revealInput);
    };
  }, []);
  return (
    <ThemeProvider
      attribute="class"
      defaultTheme="system"
      disableTransitionOnChange
      scriptProps={{ type: "application/json" }}
    >
      <HeadContent />
      <div className="manager min-h-svh">
        <Header />
        <main className="manager-body">
          <Outlet />
        </main>
      </div>
      <Toaster richColors position="top-center" visibleToasts={1} duration={2300} />
    </ThemeProvider>
  );
}

export const Route = createRootRouteWithContext<RouterContext>()({
  head: () => ({
    meta: [{ title: "Claude Hook" }],
  }),
  component: RootLayout,
});
