import { MutationCache, QueryCache, QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { RouterProvider } from 'react-router';
import { ApiRequestError } from '@/shared/api/http';
import { handleSignedOut } from '@/shared/hooks/signOut';
import { ToastProvider } from '@/shared/ui/ToastProvider';
import { router } from './router';

const queryClient: QueryClient = new QueryClient({
  // A 401 on any call means the session ended on the server: back to sign-in.
  queryCache: new QueryCache({
    onError: (error) => {
      handleSignedOut(error, queryClient);
    },
  }),
  mutationCache: new MutationCache({
    onError: (error) => {
      handleSignedOut(error, queryClient);
    },
  }),
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      refetchOnWindowFocus: false,
      // A refused or invalid request will not succeed by asking again.
      retry: (failureCount, error) =>
        !(error instanceof ApiRequestError && error.status < 500) && failureCount < 2,
    },
    mutations: { retry: false },
  },
});

export function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <ToastProvider>
        <RouterProvider router={router} />
      </ToastProvider>
    </QueryClientProvider>
  );
}
