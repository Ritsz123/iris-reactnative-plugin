module.exports = {
  dependency: {
    platforms: {
      android: {
        sourceDir: './android',
        packageImportPath: 'import com.onedge.irissdk.IrisSdkPackage;',
        packageInstance: 'new IrisSdkPackage()',
      },
      ios: null,
    },
  },
};
