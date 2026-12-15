// Published case-type versions never change (ADR 0025). Given `git diff --name-status --no-renames`
// between main and a branch, lists every version file the branch changes or removes. Adding a
// file is fine; with --no-renames a rename shows as a removal plus an addition, so it is caught.
const VERSION_FILE = /^case-types\/[^/]+\/[1-9][0-9]*\.yaml$/;

export interface Rewrite {
  file: string;
  change: 'changed' | 'removed';
}

export function rewrites(nameStatus: string): Rewrite[] {
  const found: Rewrite[] = [];
  for (const line of nameStatus.split('\n')) {
    const [status, file] = line.split('\t');
    if (!status || !file || !VERSION_FILE.test(file)) continue;
    if (status === 'D') found.push({ file, change: 'removed' });
    else if (status === 'M' || status === 'T') found.push({ file, change: 'changed' });
  }
  return found;
}
