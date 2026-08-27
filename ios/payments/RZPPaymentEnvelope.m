#import "RZPPaymentEnvelope.h"
#import "RZPNativeDataFilter.h"

static NSString *_Nullable RZPPaymentID(id data)
{
  return RZPFirstNonEmptyString(data, @[ @"razorpay_payment_id", @"payment_id", @"paymentId" ]);
}

NSString *RZPPaymentSerializeSuccessEnvelope(id paymentID, id data)
{
  @try {
    NSString *resolvedPaymentID = nil;
    if ([paymentID isKindOfClass:[NSString class]] &&
        [(NSString *)paymentID
            stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet]
                .length > 0) {
      resolvedPaymentID = paymentID;
    } else {
      resolvedPaymentID = RZPPaymentID(data);
    }
    if (resolvedPaymentID == nil) {
      return nil;
    }
    NSMutableDictionary *envelope = [@{
      @"paymentId" : resolvedPaymentID,
      @"data" : RZPFilterPublicNativeData(data),
    } mutableCopy];
    NSString *orderID = RZPFirstNonEmptyString(data, RZPPaymentOrderIDAliases());
    NSString *signature = RZPFirstNonEmptyString(data, RZPPaymentSignatureAliases());
    if (orderID != nil) {
      envelope[@"orderId"] = orderID;
    }
    if (signature != nil) {
      envelope[@"signature"] = signature;
    }
    if (![NSJSONSerialization isValidJSONObject:envelope]) {
      return nil;
    }
    NSError *error = nil;
    NSData *JSONData = [NSJSONSerialization dataWithJSONObject:envelope options:0 error:&error];
    if (JSONData == nil || error != nil) {
      return nil;
    }
    return [[NSString alloc] initWithData:JSONData encoding:NSUTF8StringEncoding];
  } @catch (__unused NSException *exception) {
    return nil;
  }
}

BOOL RZPPaymentCallbackIndicatesCancellation(int32_t code, id description)
{
  if (code == 0) {
    return YES;
  }
  @try {
    if (![description isKindOfClass:[NSString class]]) {
      return NO;
    }
    NSString *message = description;
    return [message rangeOfString:@"cancelled by user" options:NSCaseInsensitiveSearch].location !=
        NSNotFound ||
        [message rangeOfString:@"canceled by user" options:NSCaseInsensitiveSearch].location !=
        NSNotFound;
  } @catch (__unused NSException *exception) {
    return NO;
  }
}
