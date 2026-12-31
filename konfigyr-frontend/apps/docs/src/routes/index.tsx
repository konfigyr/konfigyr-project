import { Link, createFileRoute } from '@tanstack/react-router';

export const Route = createFileRoute('/')({
  component: RouteComponent,
});

function RouteComponent() {
  return (
    <main className="mx-auto grid max-w-2xl gap-4 px-4 py-24 text-center">
      <h1 className="text-4xl font-semibold">Konfigyr Docs</h1>
      <div>
        <Link to="/docs/$" params={{ _splat: '' }} className="underline underline-offset-4">
          Open the documentation
        </Link>
      </div>
    </main>
  );
}
