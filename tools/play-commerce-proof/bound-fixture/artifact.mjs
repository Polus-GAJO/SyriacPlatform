// Only this synthetic object may be downloaded by the bound test fixture.
// Never substitute an Occasion archive or use a production R2 bucket.
export const OBJECT='commerce/bound-fixture-v1.txt';
export const CONTENT='SyriacPlatform bound commerce fixture v1\n';
export const CONTENT_BYTES=new TextEncoder().encode(CONTENT).length;
