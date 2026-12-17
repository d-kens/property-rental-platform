export interface NavItem {
  label: string;
  path: string;
  icon: string;
}

export const NAV_ITEMS: NavItem[] = [
  {
    label: 'Account settings',
    path: '/account',
    icon: 'M12 12a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7ZM5 19.5c1-3.5 3.5-5 7-5s6 1.5 7 5',
  },
];
