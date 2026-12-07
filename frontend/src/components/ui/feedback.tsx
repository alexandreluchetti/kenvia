import { cn } from "@/lib/utils";

/** Inline error or success line under a form. */
export function Feedback({ error, success, className }: { error?: unknown; success?: string | null; className?: string }) {
  if (error) {
    const message = error instanceof Error ? error.message : String(error);
    return (
      <p role="alert" className={cn("text-sm text-destructive", className)}>
        {message}
      </p>
    );
  }
  if (success) return <p className={cn("text-sm text-primary", className)}>{success}</p>;
  return null;
}
