import { migrate } from './migrate.ts';
await migrate(process.env.DATABASE_URL!);
