require "json"

package = JSON.parse(File.read(File.join(__dir__, "package.json")))

Pod::Spec.new do |s|
  s.name         = "RazorpayCustomUI"
  s.version      = package["version"]
  s.summary      = package["description"]
  s.homepage     = package["homepage"]
  s.license      = package["license"]
  s.authors      = package["author"]

  # Keep one deployment target across the supported React Native range.
  s.platforms    = { :ios => "15.1" }
  s.source       = {
    :git => "https://github.com/sadbytes/react-native-razorpay-customui.git",
    :tag => "v#{s.version}"
  }

  s.source_files = [
    "ios/*.{h,m,mm,swift,cpp}",
    "ios/{assets,discovery,dispatch,external,lifecycle,payments,plugins,recommendations,sdk,subscriptions,upi,upiTurbo,wallets}/**/*.{h,m,mm,swift,cpp}"
  ]
  s.private_header_files = [
    "ios/*.h",
    "ios/{assets,discovery,dispatch,external,lifecycle,payments,recommendations,sdk,subscriptions,upi,upiTurbo,wallets}/**/*.h"
  ]

  install_modules_dependencies(s)

  # Keep the payment SDK graph exact. Razorpay Custom UI 2.2.1 declares Core
  # ~> 1.0.9; the direct Core pin prevents resolution drift across installs.
  s.dependency "razorpay-customui-pod", "2.2.1"
  s.dependency "razorpay-core-pod", "1.0.9"

  s.test_spec "FoundationTests" do |test_spec|
    test_spec.requires_app_host = true
    test_spec.source_files = "ios/__tests__/**/*.{h,m,mm}"
    test_spec.scheme = { :code_coverage => true }
  end
end
