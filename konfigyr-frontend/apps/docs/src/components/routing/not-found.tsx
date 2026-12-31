import { Link } from '@tanstack/react-router';

export function NotFound() {
  return (
    <main className="mx-auto grid max-w-2xl gap-4 px-4 py-24 text-center">
      <p className="text-2xl font-medium">404</p>
      <h1 className="text-4xl font-semibold">Page not found</h1>
      <p className="text-fd-muted-foreground">
        The page you&apos;re looking for doesn&apos;t exist, or has moved.
      </p>
      <div>
        <Link to="/docs/$" params={{ _splat: '' }} className="underline underline-offset-4">
          Back to the documentation
        </Link>
      </div>
    </main>
  );
}
