import {
  NativeModules,
  NativeEventEmitter,
  EmitterSubscription,
} from 'react-native';


const { IrisSdk: NativeIrisSdk } = NativeModules;

if (!NativeIrisSdk) {
  throw new Error(
    'IrisSdk native module not found. ' +
    'Add IrisSdkPackage to your MainApplication and rebuild.'
  );
}

const emitter = new NativeEventEmitter(NativeIrisSdk);

export interface IrisConfig {
  azureAccount: string;
  azureContainer: string;
  azureSasToken: string;
}

export interface ModelDownloadProgress {
  fileName: string;
  filePct: number;
  fileIndex: number;
  totalFiles: number;
  bytesDownloaded: number;
}

export interface IrisDetection {
  confidence: number;
  className: string;
  /** [left, top, right, bottom] */
  bbox: [number, number, number, number];
}

export interface IrisAnalysisResult {
  annotatedImageBase64: string;
  sos: Record<string, number>;
  detections: IrisDetection[];
  totalMs: number;
}

export function initialize(config: IrisConfig): Promise<void> {
  return NativeIrisSdk.initialize(
    config.azureAccount,
    config.azureContainer,
    config.azureSasToken
  );
}

export function isReady(): Promise<boolean> {
  return NativeIrisSdk.isReady();
}

export function companyId(): Promise<string | null> {
  return NativeIrisSdk.companyId();
}

export function downloadModels(
  companyId: string,
  onProgress?: (progress: ModelDownloadProgress) => void
): Promise<void> {
  let sub: EmitterSubscription | undefined;
  if (onProgress) {
    sub = emitter.addListener('IrisSdkProgress', onProgress);
  }
  return NativeIrisSdk.downloadModels(companyId).finally(() => sub?.remove());
}

/**
 * Run shelf analysis on a local image.
 *
 * @param imageUri Anything `ContentResolver.openInputStream` accepts on
 *   Android: `file://`, `content://`, or an absolute filesystem path.
 *   The image is decoded as ARGB_8888; downscale very large captures on
 *   the JS side to avoid OOM.
 */
export function analyze(imageUri: string): Promise<IrisAnalysisResult> {
  return NativeIrisSdk.analyze(imageUri);
}

export function clearModels(): Promise<void> {
  return NativeIrisSdk.clearModels();
}
