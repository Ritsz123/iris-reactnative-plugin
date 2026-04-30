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

export function analyze(imageBase64: string): Promise<IrisAnalysisResult> {
  return NativeIrisSdk.analyze(imageBase64);
}

export function clearModels(): Promise<void> {
  return NativeIrisSdk.clearModels();
}
