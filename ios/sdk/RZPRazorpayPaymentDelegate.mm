#import "RZPRazorpayPaymentDelegate.h"

#import <RazorpayCore/RazorpayCore-Swift.h>

@interface RZPRazorpayPaymentDelegate () <RazorpayPaymentCompletionProtocol>

@property (nonatomic, strong) id<RZPRazorpayPaymentCallbackTarget> target;

@end


@implementation RZPRazorpayPaymentDelegate

- (instancetype)initWithTarget:(id<RZPRazorpayPaymentCallbackTarget>)target
{
  self = [super init];
  if (self != nil) {
    _target = target;
  }
  return self;
}

- (void)onPaymentSuccess:(NSString *)paymentID andData:(NSDictionary *)response
{
  [self.target paymentDidSucceedWithID:paymentID data:response];
}

- (void)onPaymentError:(int32_t)code
           description:(NSString *)description
               andData:(NSDictionary *)response
{
  [self.target paymentDidFailWithCode:code description:description data:response];
}

@end
