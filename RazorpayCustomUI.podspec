require "json"

package = JSON.parse(File.read(File.join(__dir__, "package.json")))

Pod::Spec.new do |s|
  s.name         = "RazorpayCustomUI"
  s.version      = package["version"]
  s.summary      = package["description"]
  s.homepage     = package["homepage"]
  s.license      = package["license"]
  s.authors      = package["author"]

  s.platforms    = { :ios => "13.0" }
  s.source       = {
    :git => "https://github.com/sadbytes/react-native-razorpay-customui.git",
    :tag => "v#{s.version}"
  }

  s.source_files = "ios/**/*.{h,m,mm,swift,cpp}"
  s.private_header_files = "ios/**/*.h"

  install_modules_dependencies(s)

  # Latest Custom UI release published to CocoaPods. Razorpay's newer 2.2.0
  # distribution is SPM-only and is tracked separately in .agents/issues.
  s.dependency "razorpay-customui-pod", "2.1.5"
end
