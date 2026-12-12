import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import { savePreferences, type Me, type Preferences } from '@/shared/api/auth';
import { CURRENT_USER_KEY } from '@/shared/hooks/useCurrentUser';
import { useToast } from '@/shared/hooks/useToast';

/**
 * Light/dark theme and the collapsed sidebar, saved on the user's account (D-029). The screen
 * changes at once; if the server refuses, it changes back and says so.
 */
export function usePreferences(me: Me) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const { theme, sidebarCollapsed } = me.preferences;

  const save = useMutation({
    mutationFn: savePreferences,
    onMutate: (next: Preferences) => {
      const before = queryClient.getQueryData<Me | null>(CURRENT_USER_KEY);
      if (before) queryClient.setQueryData(CURRENT_USER_KEY, { ...before, preferences: next });
      return { before };
    },
    onError: (_error, _next, context) => {
      if (context?.before) queryClient.setQueryData(CURRENT_USER_KEY, context.before);
      toast('Your screen setting could not be saved. Try again.', 'error');
    },
  });

  // The demo's theme.css switches on <html data-theme>; the sidebar on a <body> class.
  useEffect(() => {
    const root = document.documentElement;
    root.dataset['theme'] = theme === 'DARK' ? 'dark' : 'light';
    return () => {
      delete root.dataset['theme'];
    };
  }, [theme]);

  useEffect(() => {
    document.body.classList.toggle('sb-collapsed', sidebarCollapsed);
    return () => {
      document.body.classList.remove('sb-collapsed');
    };
  }, [sidebarCollapsed]);

  return {
    theme,
    sidebarCollapsed,
    toggleTheme: () => {
      save.mutate({ theme: theme === 'DARK' ? 'LIGHT' : 'DARK', sidebarCollapsed });
    },
    setSidebarCollapsed: (collapsed: boolean) => {
      save.mutate({ theme, sidebarCollapsed: collapsed });
    },
  };
}
