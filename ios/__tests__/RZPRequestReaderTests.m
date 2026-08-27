#import <XCTest/XCTest.h>

#import "../dispatch/RZPRequestReader.h"

@interface RZPRequestReaderTests : XCTestCase
@end

@implementation RZPRequestReaderTests

- (void)testReadsRequiredNonBlankStringsAndDictionaries
{
  NSDictionary *payload = @{
    @"keyId" : @"rzp_test_fixture",
    @"options" : @{ @"method" : @"upi" },
  };

  XCTAssertEqualObjects(RZPRequestRequiredNonBlankString(payload, @"keyId"),
                        @"rzp_test_fixture");
  XCTAssertEqualObjects(RZPRequestRequiredDictionary(payload, @"options"),
                        @{ @"method" : @"upi" });
  XCTAssertNil(RZPRequestRequiredNonBlankString(@{ @"keyId" : @" \t" }, @"keyId"));
  XCTAssertNil(RZPRequestRequiredNonBlankString(@{ @"keyId" : @7 }, @"keyId"));
  XCTAssertNil(RZPRequestRequiredDictionary(@{ @"options" : @[] }, @"options"));
  XCTAssertNil(RZPRequestRequiredDictionary(NSNull.null, @"options"));
}

- (void)testDistinguishesMissingOptionalDictionaryFromWrongType
{
  NSDictionary *options = nil;
  XCTAssertTrue(RZPRequestReadOptionalDictionary(@{}, @"options", &options));
  XCTAssertNil(options);

  XCTAssertTrue(RZPRequestReadOptionalDictionary(@{ @"options" : @{ @"method" : @"card" } },
                                                 @"options",
                                                 &options));
  XCTAssertEqualObjects(options, @{ @"method" : @"card" });

  XCTAssertFalse(RZPRequestReadOptionalDictionary(@{ @"options" : @[] }, @"options", &options));
  XCTAssertNil(options);
  XCTAssertFalse(RZPRequestReadOptionalDictionary(@{ @"options" : NSNull.null },
                                                  @"options",
                                                  &options));
}

- (void)testExactFieldsRejectsMissingExtraAndNonStringKeys
{
  NSSet *fields = [NSSet setWithObject:@"keyId"];
  XCTAssertTrue(RZPRequestHasExactFields(@{ @"keyId" : @"rzp_test_fixture" }, fields));
  XCTAssertFalse(RZPRequestHasExactFields(@{}, fields));
  XCTAssertFalse(RZPRequestHasExactFields(@{
    @"keyId" : @"rzp_test_fixture",
    @"extra" : @YES,
  }, fields));
  XCTAssertFalse(RZPRequestHasExactFields(@{ @7 : @"value" }, fields));
  XCTAssertFalse(RZPRequestHasExactFields(@[], fields));
}

@end
